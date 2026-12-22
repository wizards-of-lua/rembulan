/*
 * Copyright 2026 Michael Karneim
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package net.sandius.rembulan.runtime;

import net.sandius.rembulan.LuaRuntimeException;
import net.sandius.rembulan.TableFactory;
import net.sandius.rembulan.Variable;
import net.sandius.rembulan.exec.Continuation;
import net.sandius.rembulan.exec.InvalidContinuationException;
import net.sandius.rembulan.impl.DefaultSavedState;
import net.sandius.rembulan.impl.DefaultTable;
import net.sandius.rembulan.util.Cons;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hot code reloading for code compiled with debug hooks ({@code CompilerSettings.debugHooks()}):
 * a chunk's functions get a new version, and the paused calls go on in it.
 *
 * <p>{@link #swap(Class, Class, Positions)} gives every function of a chunk's old version its
 * function in the new version: a function is the same if its {@code function} keyword is at the
 * same place (through the {@link Positions} of the edit), else if it has the same name among the
 * functions defined in the same function. From then on, a call of an old closure runs the new
 * version (with the same upvalues: {@link #redirect}), and a paused call is rebuilt in the new
 * version when it goes on ({@link #rebuild(Continuation)}, or by itself when its coroutine is
 * resumed): from the outermost frame, each frame moves to the same place in the new version, with
 * the values of its locals (a new local is nil), its loops and the subexpressions computed so far.
 * The new declarations without side effects that the frame has passed run then: a new local gets
 * its value if it is a function, a literal or {@code {}}, a new field assigned one is set if it is
 * nil (the code before the place doesn't run again, but a function or constant it adds is there). A
 * frame whose call is not in the new version any more drops the frames above it and starts its
 * statement again. A function that is not in the new version is as if its body had been deleted: no
 * old code runs any more, its closures do nothing and return nothing, and a paused call of it
 * returns nothing at once (the frames above it are dropped): the frame that waits in that call is
 * right after it, as after a step out of it.</p>
 *
 * <p>Like the debug hooks, this runs on the thread that runs the Lua code, while it is paused.</p>
 */
public final class HotReload {

	/**
	 * The name of the static string field that describes a function compiled with debug hooks:
	 * {@code <origin>;<vararg 0|1>;<registers>;<upvalues>;<nested functions>;<declarations>}:
	 * the origin {@code <pos of function keyword>|<name>} ({@code 0.0|} for a chunk), the length
	 * of the saved state's register array, the upvalues {@code <field>@<pos>} in the
	 * constructor's order, the class names of the functions defined in it, its declarations
	 * without side effects; lists separated by {@code ','}. A declaration is
	 * {@code L<pos>:<value>} (the local declared there gets the value) or
	 * {@code A<statement pos>:<block end>:<variable>/<key>...:<value>} (the statement there,
	 * in a block that ends at {@code <block end>}, {@code Z} with the function, assigns the
	 * value to a field: of the local {@code L<name>@<pos>} or the upvalue
	 * {@code U<name>@<pos>}, through the keys). A value is {@code f<pos>} (the function defined
	 * there), {@code b0}, {@code b1}, {@code i<integer>}, {@code d<hex of the float's bits>},
	 * {@code s<hex of the bytes>} or {@code t} (an empty table).
	 */
	public static final String FUNCTION_FIELD_NAME = "$fn";
	/** The name of the static field a hot reload sets in an old version (code redirects). */
	public static final String SWAP_FIELD_NAME = "$swap";
	/** The name of the instance field that holds an old closure's new version. */
	public static final String NEXT_FIELD_NAME = "$next";

	private HotReload() {
		// not to be instantiated
	}

	/** Maps a position in the old text of a chunk to the new text (an edit). */
	public interface Positions {

		/**
		 * Maps a position.
		 *
		 * @param line  the line, 1 = the first one
		 * @param column  the byte column, 1 = the line's first byte
		 * @return  the position in the new text, {@link #position(int, int)}
		 */
		long map(int line, int column);

		/**
		 * Maps a position like {@link #map(int, int)}, except that text inserted right there
		 * comes after it: the position stays at the start of the inserted text (which may have
		 * become the start of the statement there, as {@code local r = } in front of a call).
		 *
		 * @param line  the line, 1 = the first one
		 * @param column  the byte column, 1 = the line's first byte
		 * @return  the position in the new text, {@link #position(int, int)}
		 */
		default long mapBefore(int line, int column) {
			return map(line, column);
		}

	}

	/** The positions of a text that has not changed. */
	public static final Positions IDENTITY = new Positions() {
		@Override
		public long map(int line, int column) {
			return position(line, column);
		}
	};

	/**
	 * Returns a position as {@link Positions#map(int, int)} returns it.
	 *
	 * @param line  the line
	 * @param column  the column
	 * @return  the position
	 */
	public static long position(int line, int column) {
		return ((long) line << 32) | (column & 0xffffffffL);
	}

	/** The tables made for a table constructor new around a paused place. */
	private static volatile TableFactory tableFactory = DefaultTable.factory();

	/**
	 * Sets the factory of the tables that a rebuilt frame needs: a table constructor that is new
	 * around the place of a paused call gets an empty table.
	 *
	 * @param factory  the table factory
	 */
	public static void setTableFactory(TableFactory factory) {
		tableFactory = Objects.requireNonNull(factory);
	}

	static TableFactory tableFactory() {
		return tableFactory;
	}

	/** Counts the swaps: a coroutine rebuilt in an older one is rebuilt again. */
	static volatile int generation;

	/** The classes of functions that a swap did not find in the new version. */
	private static final Map<Class<?>, Boolean> DELETED =
			Collections.synchronizedMap(new WeakHashMap<Class<?>, Boolean>());

	/** What the swap field of a deleted function holds: its code redirects, to nothing. */
	private static final Object DELETED_MARK = new Object();

	/** The frame a paused call of a deleted function becomes: it returns nothing. */
	private static final Resumable RETURN_NOTHING = new Resumable() {
		@Override
		public void resume(ExecutionContext context, @Nullable Object suspendedState) {
			context.getReturnBuffer().setTo();
		}
	};

	/**
	 * Whether a frame is what a paused call of a deleted function became: it returns nothing
	 * when the call goes on; a debugger doesn't show it.
	 */
	static boolean returnsNothing(ResumeInfo frame) {
		return frame.resumable == RETURN_NOTHING;
	}

	/** The innermost frame of a paused call stack that is not {@link #returnsNothing}. */
	private static @Nullable ResumeInfo innermost(Coroutine co) {
		Cons<ResumeInfo> fs = co.pausedCallStack();
		if (fs != null && returnsNothing(fs.car)) {
			fs = fs.cdr;
		}
		return fs != null ? fs.car : null;
	}

	/** The result of a swap. */
	public static final class Result {
		/** The functions that have a new version. */
		public final int swapped;
		/** The functions not found in the new version. */
		public final int deleted;
		/**
		 * The local variables of enclosing functions that a new version uses, but its old
		 * version couldn't see (they are new): {@code nil} in each closure made before, unless
		 * a rebuild declares them ({@link Rebuild#declared}).
		 */
		public final List<NewUpvalue> newUpvalues;

		Result(int swapped, int deleted, List<NewUpvalue> newUpvalues) {
			this.swapped = swapped;
			this.deleted = deleted;
			this.newUpvalues = Collections.unmodifiableList(new ArrayList<>(newUpvalues));
		}

		@Override
		public String toString() {
			return swapped + " swapped, " + deleted + " deleted"
					+ (newUpvalues.isEmpty() ? "" : ", new upvalues " + newUpvalues);
		}
	}

	/**
	 * A local variable of an enclosing function that the new version of a function uses, but
	 * its old version couldn't see: it is new, or (rarely) the old version saw too many locals
	 * to keep them all. In the closures made before the swap, it is a new variable that is
	 * {@code nil}, shared with the call of the enclosing function that they were made in; a
	 * rebuild that moves that call past its declaration declares it, if the declaration has no
	 * side effects ({@link HotReload#rebuild(Continuation)}). Closures made afterwards have the real one.
	 * A function that only keeps such a variable (sees it, but doesn't use it) gets a new one
	 * too, but is not reported, also not when a later swap makes it use that one.
	 */
	public static final class NewUpvalue {
		/** The name the function is assigned to, as {@code M.foo}; empty if none. */
		public final String function;
		/** The line of the function's {@code function} keyword, in the new text. */
		public final int line;
		/** The name of the local variable. */
		public final String name;
		// where the variable is declared, <line>.<column> in the new text
		final String position;

		NewUpvalue(String function, int line, String name, String position) {
			this.function = Objects.requireNonNull(function);
			this.line = line;
			this.name = Objects.requireNonNull(name);
			this.position = Objects.requireNonNull(position);
		}

		@Override
		public String toString() {
			return (function.isEmpty() ? "function" : function) + "@" + line + ":" + name;
		}
	}

	/**
	 * A field that a new statement assigns a function or another value without side effects to,
	 * as {@code function M.f() ... end} or {@code function f() ... end} (a global), which a paused
	 * call had passed, but a rebuild could not set: the statement is in a block that has ended
	 * (it may not have run), a table on the way is missing, or the table has a
	 * {@code __newindex} metamethod.
	 */
	public static final class NewField {
		/** The field, as {@code M.f}; a global's name. */
		public final String name;
		/** The line of the statement, in the new text. */
		public final int line;

		NewField(String name, int line) {
			this.name = Objects.requireNonNull(name);
			this.line = line;
		}

		@Override
		public String toString() {
			return name + "@" + line;
		}
	}

	/** The result of a rebuild ({@link #rebuildWithReport(Continuation)}). */
	public static final class Rebuild {
		/** Whether a frame changed. */
		public final boolean changed;
		/**
		 * The new local variables ({@link Result#newUpvalues}) that it declared: a frame it moved
		 * had passed the declaration, which has no side effects, and the closures made in that
		 * call have the variable.
		 */
		public final List<NewUpvalue> declared;
		/** The new fields that a frame it moved had passed, but that it could not set. */
		public final List<NewField> unsetFields;

		Rebuild(boolean changed, List<NewUpvalue> declared, List<NewField> unsetFields) {
			this.changed = changed;
			this.declared = Collections.unmodifiableList(new ArrayList<>(declared));
			this.unsetFields = Collections.unmodifiableList(new ArrayList<>(unsetFields));
		}

		@Override
		public String toString() {
			return (changed ? "changed" : "unchanged")
					+ (declared.isEmpty() ? "" : ", declared " + declared)
					+ (unsetFields.isEmpty() ? "" : ", unset fields " + unsetFields);
		}
	}

	/**
	 * Gives the functions of an old version of a chunk their new version.
	 *
	 * @param oldMain  the class of the old version's main function (compiled with debug hooks,
	 *                 not swapped yet)
	 * @param newMain  the class of the new version's main function (compiled with debug hooks)
	 * @param positions  maps the positions of the old text to the new one
	 * @return  how many functions were swapped and deleted, and the outer locals that new
	 *          versions use but the old ones couldn't see
	 * @throws IllegalArgumentException  if a class was not compiled with debug hooks
	 * @throws IllegalStateException  if {@code oldMain} has already been swapped
	 */
	public static synchronized Result swap(Class<?> oldMain, Class<?> newMain, Positions positions) {
		Objects.requireNonNull(positions);
		if (FN.get(oldMain) == null || FN.get(newMain) == null) {
			throw new IllegalArgumentException("not compiled with debug hooks");
		}
		if (swapOf(oldMain) != null || DELETED.containsKey(oldMain)) {
			throw new IllegalStateException("already swapped: " + oldMain.getName());
		}
		Map<Class<?>, Class<?>> pairs = new HashMap<>();
		Map<Class<?>, List<Class<?>>> outer = new HashMap<>();
		List<Class<?>> deleted = new ArrayList<>();
		match(oldMain, newMain, positions, Collections.<Class<?>>emptyList(), pairs, outer, deleted);
		Declarations.Generation g = new Declarations.Generation();
		for (Map.Entry<Class<?>, Class<?>> e : pairs.entrySet()) {
			Swap swap = new Swap(e.getKey(), e.getValue(), positions, g,
					Objects.requireNonNull(outer.get(e.getValue())));
			setSwap(e.getKey(), swap);
			swap.addNewUpvalues(g.newUpvalues);
		}
		for (Class<?> c : deleted) {
			DELETED.put(c, Boolean.TRUE);
			setSwap(c, DELETED_MARK);
		}
		generation++;
		g.newUpvalues.sort(Comparator.comparingInt((NewUpvalue u) -> u.line)
				.thenComparing(u -> u.name));
		return new Result(pairs.size(), deleted.size(), g.newUpvalues);
	}

	/**
	 * Returns whether a function's class has been given a newer version (or was not found in
	 * it): code that reloads a chunk swaps only the newest version.
	 *
	 * @param type  the class of a function
	 * @return  {@code true} if it has been swapped
	 */
	public static boolean isSwapped(Class<?> type) {
		return swapOf(type) != null || DELETED.containsKey(type);
	}

	/**
	 * Returns whether a function's class was compiled with debug hooks, so that it can be
	 * swapped.
	 *
	 * @param type  the class of a function
	 * @return  {@code true} if it can be swapped
	 */
	public static boolean isSwappable(Class<?> type) {
		return FN.get(type) != null && SWAP_FIELD.get(type) != null;
	}

	// outer gets the functions around each new version (around: those of newClass), the innermost
	// first
	private static void match(Class<?> oldClass, Class<?> newClass, Positions positions,
			List<Class<?>> around, Map<Class<?>, Class<?>> pairs,
			Map<Class<?>, List<Class<?>>> outer, List<Class<?>> deleted) {
		pairs.put(oldClass, newClass);
		outer.put(newClass, around);
		List<Class<?>> inner = new ArrayList<>();
		inner.add(newClass);
		inner.addAll(around);
		List<Class<?>> olds = nested(oldClass);
		List<Class<?>> news = new ArrayList<>(nested(newClass));
		Map<Class<?>, Class<?>> found = new HashMap<>();
		// by the position of the function keyword
		for (Class<?> o : olds) {
			Fn of = FN.get(o);
			if (of == null || of.position.equals("0.0")) {
				continue;
			}
			String mapped = mapPosition(of.position, positions);
			for (Class<?> n : news) {
				Fn nf = FN.get(n);
				if (nf != null && nf.position.equals(mapped)) {
					found.put(o, n);
					news.remove(n);
					break;
				}
			}
		}
		// else by name
		for (Class<?> o : olds) {
			Fn of = FN.get(o);
			if (found.containsKey(o) || of == null || of.name.isEmpty()) {
				continue;
			}
			for (Class<?> n : news) {
				Fn nf = FN.get(n);
				if (nf != null && nf.name.equals(of.name)) {
					found.put(o, n);
					news.remove(n);
					break;
				}
			}
		}
		for (Class<?> o : olds) {
			Class<?> n = found.get(o);
			if (n != null) {
				match(o, n, positions, inner, pairs, outer, deleted);
			}
			else {
				deleteAll(o, deleted);
			}
		}
	}

	private static void deleteAll(Class<?> c, List<Class<?>> deleted) {
		deleted.add(c);
		for (Class<?> n : nested(c)) {
			deleteAll(n, deleted);
		}
	}

	/** The classes of the functions defined in a function. */
	static List<Class<?>> nested(Class<?> c) {
		List<Class<?>> result = new ArrayList<>();
		Fn fn = FN.get(c);
		if (fn == null) {
			return result;
		}
		for (String name : fn.nested) {
			try {
				result.add(Class.forName(name, false, c.getClassLoader()));
			}
			catch (ClassNotFoundException ex) {
				// not loaded: left out
			}
		}
		return result;
	}

	// ---------------------------------------------------------------- calls

	/**
	 * Called by an old version of a function instead of running it: calls the newest version
	 * of the closure {@code self} (made once, with the same upvalues); if its function was
	 * deleted, returns nothing.
	 *
	 * @param self  the old closure
	 * @param context  the execution context
	 * @param args  the arguments
	 * @throws ResolvedControlThrowable  if the call is paused
	 */
	public static void redirect(Object self, ExecutionContext context, @Nullable Object[] args)
			throws ResolvedControlThrowable {
		Object next = latest(self);
		if (next == null || DELETED.containsKey(next.getClass())) {
			// as if its body had been deleted
			context.getReturnBuffer().setTo();
			return;
		}
		try {
			Dispatch.call(context, next, args);
		}
		catch (UnresolvedControlThrowable ct) {
			throw ct.resolve();
		}
	}

	/**
	 * Returns the newest version of a closure: itself if its function has none.
	 *
	 * @param function  a function
	 * @return  its newest version
	 */
	public static Object latest(Object function) {
		Object f = function;
		Swap s;
		while (f != null && (s = swapOf(f.getClass())) != null) {
			f = next(f, s);
		}
		return f;
	}

	/** The next version of a closure, made once. */
	private static Object next(Object old, Swap s) {
		Field nf = NEXT_FIELD.get(old.getClass());
		synchronized (HotReload.class) {
			try {
				Object n = nf != null ? nf.get(old) : null;
				if (n == null) {
					n = s.instantiate(old);
					if (nf != null) {
						nf.set(old, n);
					}
				}
				return n;
			}
			catch (ReflectiveOperationException ex) {
				throw new IllegalStateException("hot reload: " + ex, ex);
			}
		}
	}

	/**
	 * Called by code compiled with debug hooks at the end of a round of a numeric {@code for}:
	 * the loop's limit, a Lua error if it has none (a loop new around a paused place).
	 *
	 * @param limit  the limit
	 * @return  the limit
	 */
	public static Number loopLimit(@Nullable Object limit) {
		if (limit instanceof Number) {
			return (Number) limit;
		}
		throw new LuaRuntimeException("'for' limit must be a number");
	}

	// ---------------------------------------------------------------- rebuilding

	/**
	 * Rebuilds the frames of a paused call in the newest versions of their functions now (else
	 * it happens when the call goes on), so that {@link DebugFrame#of(Continuation)} shows them.
	 * A frame moved past new declarations without side effects runs them: a new local in scope
	 * gets a function (made with the frame's variables), a literal or an empty table, shared
	 * with the closures made in the same call; a field that a new statement before the place
	 * assigns such a value to is set if it is {@code nil}, in a block around the place, through
	 * tables without metamethods.
	 *
	 * @param continuation  the continuation of a paused call, must not be {@code null}
	 * @return  {@code true} if a frame changed
	 *
	 * @throws NullPointerException  if {@code continuation} is {@code null}
	 * @throws InvalidContinuationException  if the call has gone on since {@code continuation}
	 */
	public static boolean rebuild(Continuation continuation) {
		return rebuildWithReport(continuation).changed;
	}

	/**
	 * Rebuilds like {@link #rebuild(Continuation)}, and says what the declarations did.
	 *
	 * @param continuation  the continuation of a paused call, must not be {@code null}
	 * @return  whether a frame changed, the new locals it declared and the new fields it could
	 *          not set
	 *
	 * @throws NullPointerException  if {@code continuation} is {@code null}
	 * @throws InvalidContinuationException  if the call has gone on since {@code continuation}
	 */
	public static Rebuild rebuildWithReport(Continuation continuation) {
		Declarations.Report report = new Declarations.Report();
		boolean changed = false;
		for (Cons<Coroutine> cs = Call.coroutinesOf(continuation); cs != null; cs = cs.cdr) {
			changed |= cs.car.refresh(report);
		}
		return new Rebuild(changed, report.declared, report.unsetFields);
	}

	/**
	 * Rebuilds a paused call stack of a coroutine (the innermost frame first) in the newest
	 * versions of its functions; {@code report} (if any) gets what the declarations did.
	 *
	 * @return  the new stack, or {@code stack} if nothing changed
	 */
	static @Nullable Cons<ResumeInfo> rebuild(Coroutine coroutine, Cons<ResumeInfo> stack,
			Declarations.@Nullable Report report) {
		List<ResumeInfo> frames = new ArrayList<>();
		boolean any = false;
		for (Cons<ResumeInfo> c = stack; c != null; c = c.cdr) {
			frames.add(c.car);
			Class<?> type = c.car.resumable.getClass();
			any |= swapOf(type) != null || DELETED.containsKey(type);
		}
		if (!any) {
			return stack;
		}
		Collections.reverse(frames); // the outermost first
		List<Moved> moves = new ArrayList<>();
		for (ResumeInfo f : frames) {
			moves.add(moveToNewest(f, report));
		}
		List<ResumeInfo> result = new ArrayList<>();
		int dropped = 0;
		for (int i = 0; i < frames.size(); i++) {
			ResumeInfo f = frames.get(i);
			Moved m = moves.get(i);
			if (m == GONE) {
				// the function is gone, as if its body had been deleted: the call returns
				// nothing; the frames above are gone too
				result.add(new ResumeInfo(RETURN_NOTHING, null));
				dropped += debugFrames(frames, i);
				break;
			}
			if (i + 1 < frames.size() && moves.get(i + 1) == GONE) {
				// the function it waits for is gone: the frame goes on right after the call,
				// as after a step out of it, with no results (the call itself may have changed,
				// as an upvalue that became a global, if the function was a local)
				ResumeInfo after = moveAfterCall(f, report);
				if (after != null) {
					result.add(after);
					result.add(new ResumeInfo(RETURN_NOTHING, null));
					dropped += debugFrames(frames, i + 1);
					break;
				}
			}
			if (m == null) {
				result.add(f);
				continue;
			}
			result.add(m.frame);
			if (!m.keepAbove) {
				dropped += debugFrames(frames, i + 1);
				break;
			}
		}
		coroutine.debugDepth -= dropped;
		Cons<ResumeInfo> rebuilt = null;
		for (ResumeInfo f : result) {
			rebuilt = new Cons<>(f, rebuilt);
		}
		return rebuilt;
	}

	/** The frames from {@code from} on of functions compiled with debug hooks. */
	private static int debugFrames(List<ResumeInfo> frames, int from) {
		int n = 0;
		for (int i = from; i < frames.size(); i++) {
			if (DebugFrame.info(frames.get(i).resumable.getClass()) != null) {
				n++;
			}
		}
		return n;
	}

	/** A frame moved to a new version: {@code frame == null}: its function is gone. */
	private static final class Moved {
		final @Nullable ResumeInfo frame;
		final boolean keepAbove;

		Moved(@Nullable ResumeInfo frame, boolean keepAbove) {
			this.frame = frame;
			this.keepAbove = keepAbove;
		}
	}

	private static final Moved GONE = new Moved(null, false);

	/** Moves a frame to the newest version of its function; {@code null}: no newer version. */
	private static @Nullable Moved moveToNewest(ResumeInfo f, Declarations.@Nullable Report report) {
		Class<?> type = f.resumable.getClass();
		if (DELETED.containsKey(type)) {
			return GONE;
		}
		Swap s = swapOf(type);
		if (s == null) {
			return null;
		}
		ResumeInfo current = f;
		boolean keepAbove = true;
		while (s != null) {
			Target t = target(current, s, false);
			if (t == null) {
				return GONE;
			}
			Object next = next(current.resumable, s);
			Declarations.declare(t, current.resumable.getClass(), next, s, report);
			current = new ResumeInfo((Resumable) next, new DefaultSavedState(t.point.state,
					t.registers));
			keepAbove &= t.exact;
			Class<?> nextType = next.getClass();
			if (DELETED.containsKey(nextType)) {
				return GONE;
			}
			s = swapOf(nextType);
		}
		return new Moved(current, keepAbove);
	}

	/**
	 * Moves a frame that waits in a call (its place {@code C}) right after that call (its place
	 * {@code A}, where the results of the call wait in the return buffer), in the newest version
	 * of its function; {@code null}: it doesn't wait in a call, or its function is gone.
	 */
	private static @Nullable ResumeInfo moveAfterCall(ResumeInfo f,
			Declarations.@Nullable Report report) {
		Class<?> type = f.resumable.getClass();
		DebugFrame.Info info = DebugFrame.info(type);
		if (info == null || !(f.savedState instanceof DefaultSavedState)) {
			return null;
		}
		DefaultSavedState state = (DefaultSavedState) f.savedState;
		DebugFrame.Point p = info.points.get(state.resumptionPoint());
		if (p == null || p.kind != 'C' || p.anchor.isEmpty()) {
			return null;
		}
		DebugFrame.Point a = null;
		for (DebugFrame.Point q : info.points.values()) {
			if (q.kind == 'A' && q.anchor.equals(p.anchor)) {
				a = q;
			}
		}
		if (a == null) {
			return null;
		}
		// the same registers: both places are those of the call
		ResumeInfo current = new ResumeInfo(f.resumable,
				new DefaultSavedState(a.state, state.registers()));
		Swap s = swapOf(type);
		while (s != null) {
			Target t = target(current, s, true);
			if (t == null) {
				return null;
			}
			Object next = next(current.resumable, s);
			Declarations.declare(t, current.resumable.getClass(), next, s, report);
			current = new ResumeInfo((Resumable) next, new DefaultSavedState(t.point.state,
					t.registers));
			if (DELETED.containsKey(next.getClass())) {
				return null;
			}
			s = swapOf(next.getClass());
		}
		return current;
	}

	// where a frame goes in a version: the place, its registers, an exact match?; the registers
	// of the locals new there, by the positions of their declarations
	static final class Target {
		final DebugFrame.Point point;
		final @Nullable Object[] registers;
		final boolean exact;
		final Map<String, Integer> newLocals;

		Target(DebugFrame.Point point, @Nullable Object[] registers, boolean exact,
				Map<String, Integer> newLocals) {
			this.point = point;
			this.registers = registers;
			this.exact = exact;
			this.newLocals = newLocals;
		}
	}

	/**
	 * Where a frame goes in the version {@code to}; {@code null}: nowhere.
	 *
	 * @param byPosition  whether a place whose anchor isn't there may be found by its mapped
	 *                    position: the place right after a call whose callee changed its shape
	 */
	private static @Nullable Target target(ResumeInfo f, Swap s, boolean byPosition) {
		Positions positions = s.positions;
		Class<?> to = s.next;
		Class<?> from = f.resumable.getClass();
		DebugFrame.Info oldInfo = DebugFrame.info(from);
		DebugFrame.Info newInfo = DebugFrame.info(to);
		if (oldInfo == null || newInfo == null || !(f.savedState instanceof DefaultSavedState)) {
			return null;
		}
		DefaultSavedState state = (DefaultSavedState) f.savedState;
		DebugFrame.Point p = oldInfo.points.get(state.resumptionPoint());
		if (p == null) {
			return null;
		}
		boolean exact = true;
		DebugFrame.Point np = samePlace(p, positions, newInfo);
		if (np == null && byPosition) {
			np = atPosition(p, positions, newInfo);
		}
		if (np == null) {
			exact = false;
			np = statementStart(p, positions, newInfo);
		}
		if (np == null) {
			return null;
		}
		Map<String, Integer> newLocals = new HashMap<>();
		@Nullable Object[] regs = registers(p, state.registers(), FN.get(from), np, FN.get(to),
				positions, s.generation, newLocals);
		return new Target(np, regs, exact, newLocals);
	}

	/**
	 * The same place in another version: same kind, same anchor; or {@code null}. If the anchor
	 * isn't there, the one whose statement starts where text was inserted in front of the old
	 * statement start (the statement {@code f(x)} became {@code local r = f(x)}).
	 */
	private static DebugFrame.@Nullable Point samePlace(DebugFrame.Point p, Positions positions,
			DebugFrame.Info info) {
		DebugFrame.Point q = withAnchor(p, mapPositions(p.anchor, positions), info);
		if (q == null) {
			String before = mapStatementBefore(p.anchor, positions);
			if (before != null) {
				q = withAnchor(p, before, info);
			}
		}
		return q;
	}

	/** The place of {@code p}'s kind at its mapped line and column, or {@code null}. */
	private static DebugFrame.@Nullable Point atPosition(DebugFrame.Point p, Positions positions,
			DebugFrame.Info info) {
		if (p.line <= 0 || p.column <= 0) {
			return null;
		}
		long at = positions.map(p.line, p.column);
		for (DebugFrame.Point q : info.points.values()) {
			if (q.kind == p.kind && position(q.line, q.column) == at) {
				return q;
			}
		}
		return null;
	}

	/** The place of {@code p}'s kind with an anchor (mapped already), or {@code null}. */
	private static DebugFrame.@Nullable Point withAnchor(DebugFrame.Point p, String anchor,
			DebugFrame.Info info) {
		if (p.kind == 'Z') {
			for (DebugFrame.Point q : info.points.values()) {
				if (q.kind == 'Z') {
					return q;
				}
			}
			return null;
		}
		if (p.anchor.isEmpty() || p.kind == 'O') {
			return null;
		}
		for (DebugFrame.Point q : info.points.values()) {
			if (q.kind == p.kind && q.anchor.equals(anchor)) {
				return q;
			}
		}
		return null;
	}

	/**
	 * An anchor that starts with the position of a statement ({@code S}, {@code H}, {@code W},
	 * a call), mapped with that position before text inserted there; else {@code null}.
	 */
	static @Nullable String mapStatementBefore(String anchor, Positions positions) {
		if (anchor.isEmpty() || positions == IDENTITY) {
			return null;
		}
		char c = anchor.charAt(0);
		int start = c == 'S' || c == 'H' || c == 'W' ? 1 : Character.isDigit(c) ? 0 : -1;
		if (start < 0) {
			return null;
		}
		int end = start;
		while (end < anchor.length()
				&& (Character.isDigit(anchor.charAt(end)) || anchor.charAt(end) == '.')) {
			end++;
		}
		String pos = anchor.substring(start, end);
		if (pos.indexOf('.') < 0) {
			return null;
		}
		return anchor.substring(0, start) + mapPositionBefore(pos, positions)
				+ mapPositions(anchor.substring(end), positions);
	}

	/**
	 * The start of the statement of a place in another version: the statement at the mapped
	 * position, else one that starts where text was inserted in front of it, else the first
	 * statement or block end after it, else the end of the function.
	 */
	private static DebugFrame.@Nullable Point statementStart(DebugFrame.Point p, Positions positions,
			DebugFrame.Info info) {
		long at;
		long atBefore = Long.MIN_VALUE;
		if (p.statement.equals("Z")) {
			at = Long.MAX_VALUE;
		}
		else if (!p.statement.isEmpty()) {
			at = parseMapped(p.statement, positions);
			atBefore = parsePosition(mapPositionBefore(p.statement, positions));
		}
		else {
			at = positions.map(p.line, 1);
		}
		DebugFrame.Point best = null;
		long bestAt = Long.MAX_VALUE;
		DebugFrame.Point before = null;
		DebugFrame.Point end = null;
		DebugFrame.Point last = null;
		long lastAt = Long.MIN_VALUE;
		for (DebugFrame.Point q : info.points.values()) {
			if (q.kind == 'Z') {
				end = q;
				continue;
			}
			if (q.kind != 'S' && q.kind != 'B') {
				continue;
			}
			long qAt = parsePosition(q.anchor.substring(1));
			if (q.kind == 'S' && qAt > lastAt) {
				last = q;
				lastAt = qAt;
			}
			if (q.kind == 'S' && qAt == atBefore) {
				before = q;
			}
			if (qAt >= at && (qAt < bestAt || (qAt == bestAt && q.kind == 'S'))) {
				best = q;
				bestAt = qAt;
			}
		}
		if (best != null && (bestAt == at || before == null)) {
			return best;
		}
		if (before != null) {
			return before;
		}
		return end != null ? end : last;
	}

	// in a swap (generation), a new local that closures share gets the variable of the call
	// (NewLocals); newLocals gets the registers of the new locals
	private static @Nullable Object[] registers(DebugFrame.Point p, @Nullable Object @Nullable [] old, Fn oldFn,
			DebugFrame.Point np, Fn newFn, Positions positions, Declarations.@Nullable Generation generation,
			Map<String, Integer> newLocals) {
		int size = newFn != null ? newFn.registers : 0;
		for (Integer r : np.registers.keySet()) {
			size = Math.max(size, r + 1);
		}
		@Nullable Object[] regs = new Object[size];
		if (old == null) {
			old = new Object[0];
		}
		if (newFn != null && newFn.vararg && size > 0) {
			regs[0] = oldFn != null && oldFn.vararg && old.length > 0 && old[0] instanceof Object[]
					? old[0] : new Object[0];
		}

		// the old registers, by what they hold (positions mapped)
		Map<String, Integer> byWhat = new HashMap<>();
		List<Local> oldLocals = new ArrayList<>();
		for (Map.Entry<Integer, String> e : p.registers.entrySet()) {
			String what = e.getValue();
			if (what.startsWith("L")) {
				Local l = Local.parse(what, e.getKey());
				l.position = mapPosition(l.position, positions);
				oldLocals.add(l);
			}
			else if (!what.equals("?")) {
				byWhat.put(mapPositions(what, positions), e.getKey());
			}
		}
		List<Local> locals = new ArrayList<>();
		Set<String> newPositions = new HashSet<>();
		for (Map.Entry<Integer, String> e : np.registers.entrySet()) {
			if (e.getValue().startsWith("L")) {
				Local l = Local.parse(e.getValue(), e.getKey());
				locals.add(l);
				newPositions.add(l.position);
			}
		}

		// a position that two old locals map to (one edit replaced both) tells no rename
		Map<String, Integer> mappedTo = new HashMap<>();
		for (Local ol : oldLocals) {
			Integer n = mappedTo.get(ol.position);
			mappedTo.put(ol.position, n == null ? 1 : n + 1);
		}
		Set<Local> used = new HashSet<>();
		List<Variable> call = new ArrayList<>();
		for (Local nl : locals) {
			Local from = null;
			// the same declaration (also renamed)
			if (!nl.position.equals("0.0")) {
				for (Local ol : oldLocals) {
					if (!used.contains(ol) && ol.position.equals(nl.position)
							&& Objects.requireNonNull(mappedTo.get(ol.position)) == 1) {
						from = ol;
					}
				}
			}
			// else by name: an old local not declared at a new one's place, the innermost
			if (from == null) {
				for (Local ol : oldLocals) {
					if (!used.contains(ol) && ol.name.equals(nl.name)
							&& (ol.position.equals("0.0") || !newPositions.contains(ol.position)
									|| Objects.requireNonNull(mappedTo.get(ol.position)) > 1)) {
						from = ol;
					}
				}
			}
			Object value = null;
			boolean boxed = false;
			if (from != null) {
				used.add(from);
				value = from.register < old.length ? old[from.register] : null;
				boxed = from.boxed && value instanceof Variable;
			}
			else if (!nl.position.equals("0.0")) {
				newLocals.put(nl.position, nl.register);
			}
			if (nl.boxed && boxed) {
				call.add((Variable) Objects.requireNonNull(value));
			}
			if (nl.boxed) {
				regs[nl.register] = boxed ? value : new Variable(value);
			}
			else {
				regs[nl.register] = boxed ? ((Variable) Objects.requireNonNull(value)).get() : value;
			}
		}

		for (Map.Entry<Integer, String> e : np.registers.entrySet()) {
			String what = e.getValue();
			if (what.startsWith("L") || what.equals("?")) {
				continue;
			}
			Integer from = byWhat.get(what);
			if (from != null && from < old.length) {
				regs[e.getKey()] = old[from];
			}
			else if (what.startsWith("N")) {
				// a table constructor new around the place: an empty table, never nil
				regs[e.getKey()] = tableFactory.newTable();
			}
		}
		if (generation != null && !newLocals.isEmpty()) {
			Declarations.NewLocals nls = generation.newLocals(call);
			for (Map.Entry<String, Integer> e : newLocals.entrySet()) {
				if (regs[e.getValue()] instanceof Variable) {
					regs[e.getValue()] = nls.variable(e.getKey());
				}
			}
		}
		return regs;
	}

	/** A local in the debug info: {@code L<name>@<pos>[*]}. */
	static final class Local {
		final String name;
		String position;
		final boolean boxed;
		final int register;

		private Local(String name, String position, boolean boxed, int register) {
			this.name = name;
			this.position = position;
			this.boxed = boxed;
			this.register = register;
		}

		static Local parse(String what, int register) {
			boolean boxed = what.endsWith("*");
			String s = boxed ? what.substring(0, what.length() - 1) : what;
			int at = s.indexOf('@');
			return new Local(s.substring(1, at), s.substring(at + 1), boxed, register);
		}
	}

	// ---------------------------------------------------------------- jumping

	/**
	 * The places in the innermost frame of a paused call where it can go on: the statements
	 * that start in a line of its function.
	 *
	 * @param continuation  the continuation of a paused call, must not be {@code null}
	 * @param line  the line
	 * @return  the columns of the statements that start in that line (byte columns), empty if
	 *          none or the frame has no debug info
	 *
	 * @throws NullPointerException  if {@code continuation} is {@code null}
	 * @throws InvalidContinuationException  if the call has gone on since {@code continuation}
	 */
	public static List<Integer> jumpTargets(Continuation continuation, int line) {
		List<Integer> result = new ArrayList<>();
		Cons<Coroutine> cs = Call.coroutinesOf(continuation);
		ResumeInfo top = cs != null ? innermost(cs.car) : null;
		DebugFrame.Info info = top != null ? DebugFrame.info(top.resumable.getClass()) : null;
		if (info == null) {
			return result;
		}
		for (DebugFrame.Point p : info.points.values()) {
			if (p.kind == 'S' && p.line == line && !result.contains(p.column)) {
				result.add(p.column);
			}
		}
		Collections.sort(result);
		return result;
	}

	/**
	 * Moves the innermost frame of a paused call to the start of another statement of its
	 * function ("jump to cursor"): the call goes on there, with the values of its locals; a local
	 * not in scope before is nil, a loop not entered before has no state (an error at its end).
	 *
	 * @param continuation  the continuation of a paused call, must not be {@code null}
	 * @param line  the line of the statement
	 * @param column  its column (byte column), or 0 for the first statement in the line
	 * @return  {@code false} if no statement starts there
	 *
	 * @throws NullPointerException  if {@code continuation} is {@code null}
	 * @throws InvalidContinuationException  if the call has gone on since {@code continuation}
	 */
	public static boolean jump(Continuation continuation, int line, int column) {
		Cons<Coroutine> cs = Call.coroutinesOf(continuation);
		ResumeInfo f = cs != null ? innermost(cs.car) : null;
		if (cs == null || f == null) {
			return false;
		}
		Coroutine co = cs.car;
		DebugFrame.Info info = DebugFrame.info(f.resumable.getClass());
		if (info == null || !(f.savedState instanceof DefaultSavedState)) {
			return false;
		}
		DefaultSavedState state = (DefaultSavedState) f.savedState;
		DebugFrame.Point p = info.points.get(state.resumptionPoint());
		if (p == null) {
			return false;
		}
		DebugFrame.Point to = null;
		for (DebugFrame.Point q : info.points.values()) {
			if (q.kind == 'S' && q.line == line && (column <= 0 || q.column == column)
					&& (to == null || q.column < to.column)) {
				to = q;
			}
		}
		if (to == null) {
			return false;
		}
		Fn fn = FN.get(f.resumable.getClass());
		@Nullable Object[] regs = registers(p, state.registers(), fn, to, fn, IDENTITY, null,
				new HashMap<String, Integer>());
		// (a frame above, of a deleted function, is dropped: the call is over)
		if (!co.replacePausedFrame(f, new ResumeInfo(f.resumable,
				new DefaultSavedState(to.state, regs)), true)) {
			return false;
		}
		co.stoppedError = null;
		return true;
	}

	// ---------------------------------------------------------------- positions

	private static final Pattern POSITION = Pattern.compile("(\\d+)\\.(\\d+)");

	/** Maps every position in a description ({@code <line>.<column>}, not {@code 0.0}). */
	static String mapPositions(String s, Positions positions) {
		if (positions == IDENTITY || s.indexOf('.') < 0) {
			return s;
		}
		Matcher m = POSITION.matcher(s);
		StringBuffer sb = new StringBuffer();
		while (m.find()) {
			m.appendReplacement(sb, mapPosition(m.group(), positions));
		}
		m.appendTail(sb);
		return sb.toString();
	}

	/** Maps a position {@code <line>.<column>} ({@code 0.0} stays). */
	static String mapPosition(String pos, Positions positions) {
		if (pos.equals("0.0") || positions == IDENTITY) {
			return pos;
		}
		int dot = pos.indexOf('.');
		if (dot < 0) {
			return pos;
		}
		try {
			long p = positions.map(Integer.parseInt(pos.substring(0, dot)),
					Integer.parseInt(pos.substring(dot + 1)));
			return (p >>> 32) + "." + (int) p;
		}
		catch (NumberFormatException ex) {
			return pos;
		}
	}

	/** Maps a position {@code <line>.<column>} with {@link Positions#mapBefore(int, int)}. */
	static String mapPositionBefore(String pos, Positions positions) {
		if (pos.equals("0.0") || positions == IDENTITY) {
			return pos;
		}
		int dot = pos.indexOf('.');
		if (dot < 0) {
			return pos;
		}
		try {
			long p = positions.mapBefore(Integer.parseInt(pos.substring(0, dot)),
					Integer.parseInt(pos.substring(dot + 1)));
			return (p >>> 32) + "." + (int) p;
		}
		catch (NumberFormatException ex) {
			return pos;
		}
	}

	private static long parseMapped(String pos, Positions positions) {
		return parsePosition(mapPosition(pos, positions));
	}

	static long parsePosition(String pos) {
		int end = 0;
		while (end < pos.length() && (Character.isDigit(pos.charAt(end)) || pos.charAt(end) == '.')) {
			end++;
		}
		String s = pos.substring(0, end);
		int dot = s.indexOf('.');
		if (dot < 0) {
			return Long.MAX_VALUE;
		}
		return position(Integer.parseInt(s.substring(0, dot)), Integer.parseInt(s.substring(dot + 1)));
	}

	// ---------------------------------------------------------------- class info

	/** The description of a compiled function ({@link #FUNCTION_FIELD_NAME}). */
	static final class Fn {
		final String position;
		final String name;
		final boolean vararg;
		final int registers;
		/** The upvalues in the constructor's order: field, name, declaration position. */
		final List<String[]> upvalues = new ArrayList<>();
		final List<String> nested = new ArrayList<>();
		final List<Declarations.Declaration> declarations = new ArrayList<>();

		Fn(String encoded) {
			// <origin>;<vararg>;<registers>;<upvalues>;<nested>;<declarations>: the name in the
			// origin may have a ';' (t["a;b"] = function ... end), the other parts have none
			String[] parts = new String[6];
			int end = encoded.length();
			for (int i = 5; i > 0; i--) {
				int semicolon = encoded.lastIndexOf(';', end - 1);
				parts[i] = encoded.substring(semicolon + 1, end);
				end = semicolon;
			}
			parts[0] = encoded.substring(0, end);
			String origin = parts[0];
			int bar = origin.indexOf('|');
			position = bar >= 0 ? origin.substring(0, bar) : origin;
			name = bar >= 0 ? origin.substring(bar + 1) : "";
			vararg = parts[1].equals("1");
			registers = Integer.parseInt(parts[2]);
			if (!parts[3].isEmpty()) {
				for (String u : parts[3].split(",")) {
					int eq = u.indexOf('=');
					int at = u.lastIndexOf('@');
					upvalues.add(new String[] {
							u.substring(0, eq), u.substring(eq + 1, at), u.substring(at + 1) });
				}
			}
			if (!parts[4].isEmpty()) {
				Collections.addAll(nested, parts[4].split(","));
			}
			if (!parts[5].isEmpty()) {
				for (String d : parts[5].split(",")) {
					declarations.add(new Declarations.Declaration(d));
				}
			}
		}
	}

	/** The class info of a function compiled with debug hooks, or {@code null}. */
	static Fn fn(Class<?> type) {
		return FN.get(type);
	}

	private static final ClassValue<Fn> FN = new ClassValue<Fn>() {
		@Override
		protected @Nullable Fn computeValue(Class<?> type) {
			try {
				Field f = type.getField(FUNCTION_FIELD_NAME);
				Object v = f.get(null);
				return v instanceof String ? new Fn((String) v) : null;
			}
			catch (NoSuchFieldException | IllegalAccessException | RuntimeException ex) {
				return null;
			}
		}
	};

	private static final ClassValue<Field> SWAP_FIELD = new ClassValue<Field>() {
		@Override
		protected @Nullable Field computeValue(Class<?> type) {
			try {
				Field f = type.getField(SWAP_FIELD_NAME);
				return Modifier.isStatic(f.getModifiers()) ? f : null;
			}
			catch (NoSuchFieldException | RuntimeException ex) {
				return null;
			}
		}
	};

	private static final ClassValue<Field> NEXT_FIELD = new ClassValue<Field>() {
		@Override
		protected @Nullable Field computeValue(Class<?> type) {
			try {
				return type.getField(NEXT_FIELD_NAME);
			}
			catch (NoSuchFieldException | RuntimeException ex) {
				return null;
			}
		}
	};

	private static @Nullable Swap swapOf(Class<?> type) {
		Field f = SWAP_FIELD.get(type);
		if (f == null) {
			return null;
		}
		try {
			Object s = f.get(null);
			return s instanceof Swap ? (Swap) s : null;
		}
		catch (IllegalAccessException ex) {
			return null;
		}
	}

	private static void setSwap(Class<?> type, Object swap) {
		Field f = SWAP_FIELD.get(type);
		if (f == null) {
			throw new IllegalArgumentException("not compiled with debug hooks: " + type.getName());
		}
		try {
			f.set(null, swap);
		}
		catch (IllegalAccessException ex) {
			throw new IllegalStateException("hot reload: " + ex, ex);
		}
	}

	/** An old function's new version, and how its closures become closures of it. */
	static final class Swap {
		final Class<?> next;
		final Positions positions;
		final Declarations.Generation generation;
		// the functions around the new version, the innermost first
		private final List<Class<?>> outer;
		private final Fn newFn;
		/** Per upvalue of the new version: the old version's field that holds it, or null. */
		private final @Nullable Field[] from;
		private final @Nullable Constructor<?> constructor;
		private final @Nullable Field instance;

		Swap(Class<?> old, Class<?> next, Positions positions, Declarations.Generation generation,
				List<Class<?>> outer) {
			this.next = Objects.requireNonNull(next);
			this.positions = Objects.requireNonNull(positions);
			this.generation = Objects.requireNonNull(generation);
			this.outer = Objects.requireNonNull(outer);
			Fn oldFn = FN.get(old);
			Fn newFn = FN.get(next);
			this.newFn = newFn;
			from = new Field[newFn.upvalues.size()];
			boolean[] taken = new boolean[oldFn.upvalues.size()];
			for (int i = 0; i < from.length; i++) {
				String[] nu = newFn.upvalues.get(i);
				int match = -1;
				// the same declaration (also renamed)
				if (!nu[2].equals("0.0")) {
					for (int j = 0; j < oldFn.upvalues.size() && match < 0; j++) {
						String[] ou = oldFn.upvalues.get(j);
						if (!taken[j] && mapPosition(ou[2], positions).equals(nu[2])) {
							match = j;
						}
					}
				}
				// else by name (_ENV too)
				for (int j = 0; j < oldFn.upvalues.size() && match < 0; j++) {
					String[] ou = oldFn.upvalues.get(j);
					if (!taken[j] && ou[1].equals(nu[1])) {
						match = j;
					}
				}
				if (match >= 0) {
					taken[match] = true;
					from[i] = field(old, oldFn.upvalues.get(match)[0]);
				}
			}
			Constructor<?> ctor = null;
			Field inst = null;
			if (from.length == 0) {
				for (Field f : next.getDeclaredFields()) {
					if (Modifier.isStatic(f.getModifiers()) && f.getType() == next) {
						inst = f;
						inst.setAccessible(true);
					}
				}
			}
			if (inst == null) {
				for (Constructor<?> c : next.getDeclaredConstructors()) {
					if (c.getParameterTypes().length == from.length) {
						ctor = c;
						ctor.setAccessible(true);
					}
				}
				if (ctor == null) {
					throw new IllegalArgumentException("no constructor: " + next.getName());
				}
			}
			this.constructor = ctor;
			this.instance = inst;
		}

		// the upvalues the new version uses and no upvalue of the old one stands for (not the kept
		// ones)
		void addNewUpvalues(List<NewUpvalue> result) {
			for (int i = 0; i < from.length; i++) {
				String field = newFn.upvalues.get(i)[0];
				String name = newFn.upvalues.get(i)[1];
				if (from[i] == null && !field.startsWith("$") && !name.equals("_ENV")) {
					String p = newFn.position;
					int dot = p.indexOf('.');
					int line = Integer.parseInt(dot >= 0 ? p.substring(0, dot) : p);
					result.add(new NewUpvalue(newFn.name, line, name, newFn.upvalues.get(i)[2]));
				}
			}
		}

		private static @Nullable Field field(Class<?> type, String name) {
			try {
				Field f = type.getDeclaredField(name);
				f.setAccessible(true);
				return f;
			}
			catch (NoSuchFieldException ex) {
				return null;
			}
		}

		Object instantiate(Object old) throws ReflectiveOperationException {
			if (instance != null) {
				return instance.get(null);
			}
			Object[] args = new Object[from.length];
			for (int i = 0; i < args.length; i++) {
				Object v = from[i] != null ? from[i].get(old) : null;
				args[i] = v instanceof Variable ? v : newVariable(old, i);
			}
			return Objects.requireNonNull(constructor).newInstance(args);
		}

		// a local new in an enclosing function is the one of the call the old closure was made in
		// (NewLocals, found through the locals of that call that it has); else a new one
		private Variable newVariable(Object old, int index) throws IllegalAccessException {
			String position = newFn.upvalues.get(index)[2];
			if (!position.equals("0.0")) {
				for (Class<?> c : outer) {
					Set<String> locals = Declarations.LOCALS.get(c);
					if (locals.contains(position)) {
						List<Variable> call = new ArrayList<>();
						for (int i = 0; i < from.length; i++) {
							Field f = from[i];
							Object v = f != null ? f.get(old) : null;
							if (v instanceof Variable && locals.contains(newFn.upvalues.get(i)[2])) {
								call.add((Variable) v);
							}
						}
						return generation.newLocals(call).variable(position);
					}
				}
			}
			return new Variable(null);
		}
	}


}
