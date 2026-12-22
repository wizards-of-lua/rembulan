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
	 * The name of the static string field that describes a function compiled with debug hooks
	 * ({@link FunctionInfo#encode()}).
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
		// where the variable is declared, in the new text
		final Position position;

		NewUpvalue(FunctionInfo function, LocalInfo local) {
			this.function = function.name;
			this.line = function.position.line();
			this.name = local.name();
			this.position = local.position();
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
		if (FunctionInfo.of(oldMain) == null || FunctionInfo.of(newMain) == null) {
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
		return FunctionInfo.of(type) != null && SWAP_FIELD.get(type) != null;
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
		List<Class<?>> olds = FunctionInfo.nested(oldClass);
		List<Class<?>> news = FunctionInfo.nested(newClass);
		Map<Class<?>, Class<?>> found = new HashMap<>();
		// by the position of the function keyword
		for (Class<?> o : olds) {
			FunctionInfo of = FunctionInfo.of(o);
			if (of == null || of.isMainChunk()) {
				continue;
			}
			Position mapped = of.position.map(positions);
			for (Class<?> n : news) {
				FunctionInfo nf = FunctionInfo.of(n);
				if (nf != null && nf.position.equals(mapped)) {
					found.put(o, n);
					news.remove(n);
					break;
				}
			}
		}
		// else by name
		for (Class<?> o : olds) {
			FunctionInfo of = FunctionInfo.of(o);
			if (found.containsKey(o) || of == null || of.name.isEmpty()) {
				continue;
			}
			for (Class<?> n : news) {
				FunctionInfo nf = FunctionInfo.of(n);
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
		for (Class<?> n : FunctionInfo.nested(c)) {
			deleteAll(n, deleted);
		}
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
			if (DebugInfo.of(frames.get(i).resumable.getClass()) != null) {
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
		DebugInfo info = DebugInfo.of(type);
		if (info == null || !(f.savedState instanceof DefaultSavedState)) {
			return null;
		}
		DefaultSavedState state = (DefaultSavedState) f.savedState;
		DebugInfo.Point p = info.point(state.resumptionPoint());
		if (p == null || p.kind != DebugInfo.Kind.CALL || p.origin == null) {
			return null;
		}
		DebugInfo.Point a = null;
		for (DebugInfo.Point q : info.points()) {
			if (q.kind == DebugInfo.Kind.AFTER_CALL && p.origin.equals(q.origin)) {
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
		final DebugInfo.Point point;
		final @Nullable Object[] registers;
		final boolean exact;
		final Map<Position, Integer> newLocals;

		Target(DebugInfo.Point point, @Nullable Object[] registers, boolean exact,
				Map<Position, Integer> newLocals) {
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
		DebugInfo oldInfo = DebugInfo.of(from);
		DebugInfo newInfo = DebugInfo.of(to);
		if (oldInfo == null || newInfo == null || !(f.savedState instanceof DefaultSavedState)) {
			return null;
		}
		DefaultSavedState state = (DefaultSavedState) f.savedState;
		DebugInfo.Point p = oldInfo.point(state.resumptionPoint());
		if (p == null) {
			return null;
		}
		boolean exact = true;
		DebugInfo.Point np = samePlace(p, positions, newInfo);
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
		Map<Position, Integer> newLocals = new HashMap<>();
		@Nullable Object[] regs = registers(p, state.registers(), FunctionInfo.of(from), np,
				FunctionInfo.of(to), positions, s.generation, newLocals);
		return new Target(np, regs, exact, newLocals);
	}

	// the same place in another version: same kind, same origin; or null. If the origin isn't
	// there, the one whose statement starts where text was inserted in front of the old statement
	// start (the statement f(x) became local r = f(x)).
	private static DebugInfo.@Nullable Point samePlace(DebugInfo.Point p, Positions positions,
			DebugInfo info) {
		if (p.origin == null || p.kind == DebugInfo.Kind.OTHER) {
			return null;
		}
		DebugInfo.Point q = withOrigin(p, p.origin.map(positions), info);
		if (q == null) {
			Origin before = p.origin.mapBefore(positions);
			if (before != null) {
				q = withOrigin(p, before, info);
			}
		}
		return q;
	}

	// the place of p's kind at its mapped line and column, or null
	private static DebugInfo.@Nullable Point atPosition(DebugInfo.Point p, Positions positions,
			DebugInfo info) {
		if (p.line <= 0 || p.column <= 0) {
			return null;
		}
		Position at = new Position(p.line, p.column).map(positions);
		for (DebugInfo.Point q : info.points()) {
			if (q.kind == p.kind && at.equals(new Position(q.line, q.column))) {
				return q;
			}
		}
		return null;
	}

	// the place of p's kind with an origin (mapped already), or null
	private static DebugInfo.@Nullable Point withOrigin(DebugInfo.Point p, Origin origin,
			DebugInfo info) {
		for (DebugInfo.Point q : info.points()) {
			if (q.kind == p.kind && origin.equals(q.origin)) {
				return q;
			}
		}
		return null;
	}

	// the start of the statement of a place in another version: the statement at the mapped
	// position, else one that starts where text was inserted in front of it, else the first
	// statement or block end after it, else the end of the function.
	private static DebugInfo.@Nullable Point statementStart(DebugInfo.Point p, Positions positions,
			DebugInfo info) {
		Position at = p.statement.isKnown()
				? p.statement.map(positions)
				: new Position(p.line, 1).map(positions);
		Position atBefore = p.statement.isKnown() ? p.statement.mapBefore(positions) : null;
		DebugInfo.Point best = null;
		Position bestAt = Position.END;
		DebugInfo.Point before = null;
		DebugInfo.Point end = null;
		DebugInfo.Point last = null;
		Position lastAt = Position.UNKNOWN;
		for (DebugInfo.Point q : info.points()) {
			if (q.kind == DebugInfo.Kind.FUNCTION_END) {
				end = q;
				continue;
			}
			boolean statement = q.kind == DebugInfo.Kind.STATEMENT;
			if (!statement && q.kind != DebugInfo.Kind.BLOCK_END) {
				continue;
			}
			Position qAt = q.statement;
			if (statement && qAt.compareTo(lastAt) > 0) {
				last = q;
				lastAt = qAt;
			}
			if (statement && qAt.equals(atBefore)) {
				before = q;
			}
			if (qAt.compareTo(at) >= 0
					&& (qAt.compareTo(bestAt) < 0 || (qAt.equals(bestAt) && statement))) {
				best = q;
				bestAt = qAt;
			}
		}
		if (best != null && (bestAt.equals(at) || before == null)) {
			return best;
		}
		if (before != null) {
			return before;
		}
		return end != null ? end : last;
	}

	// in a swap (generation), a new local that closures share gets the variable of the call
	// (NewLocals); newLocals gets the registers of the new locals
	private static @Nullable Object[] registers(DebugInfo.Point p, @Nullable Object @Nullable [] old,
			@Nullable FunctionInfo oldFn, DebugInfo.Point np, @Nullable FunctionInfo newFn, Positions positions,
			Declarations.@Nullable Generation generation, Map<Position, Integer> newLocals) {
		int size = newFn != null ? newFn.registers : 0;
		for (DebugInfo.Register r : np.registers) {
			size = Math.max(size, r.index + 1);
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
		Map<Origin, Integer> byOrigin = new HashMap<>();
		List<DebugInfo.Register> oldLocals = new ArrayList<>();
		for (DebugInfo.Register r : p.registers) {
			DebugInfo.Register mapped = r.map(positions);
			if (mapped.local != null) {
				oldLocals.add(mapped);
			}
			else if (mapped.origin != null) {
				byOrigin.put(mapped.origin, mapped.index);
			}
		}
		Set<Position> newPositions = new HashSet<>();
		for (DebugInfo.Register r : np.registers) {
			if (r.local != null) {
				newPositions.add(r.local.position());
			}
		}

		// a position that two old locals map to (one edit replaced both) tells no rename
		Set<Position> mappedTo = new HashSet<>();
		Set<Position> ambiguous = new HashSet<>();
		for (DebugInfo.Register r : oldLocals) {
			Position at = Objects.requireNonNull(r.local).position();
			if (!mappedTo.add(at)) {
				ambiguous.add(at);
			}
		}
		Set<DebugInfo.Register> used = new HashSet<>();
		List<Variable> call = new ArrayList<>();
		for (DebugInfo.Register nr : np.registers) {
			LocalInfo nl = nr.local;
			if (nl == null) {
				continue;
			}
			DebugInfo.Register from = null;
			// the same declaration (also renamed)
			if (nl.position().isKnown() && !ambiguous.contains(nl.position())) {
				for (DebugInfo.Register or : oldLocals) {
					if (!used.contains(or) && Objects.requireNonNull(or.local).position().equals(nl.position())) {
						from = or;
					}
				}
			}
			// else by name: an old local not declared at a new one's place, the innermost
			if (from == null) {
				for (DebugInfo.Register or : oldLocals) {
					LocalInfo ol = Objects.requireNonNull(or.local);
					if (!used.contains(or) && ol.name().equals(nl.name())
							&& (!ol.position().isKnown() || !newPositions.contains(ol.position())
									|| ambiguous.contains(ol.position()))) {
						from = or;
					}
				}
			}
			Object value = null;
			boolean boxed = false;
			if (from != null) {
				used.add(from);
				value = from.index < old.length ? old[from.index] : null;
				boxed = from.shared && value instanceof Variable;
			}
			else if (nl.position().isKnown()) {
				newLocals.put(nl.position(), nr.index);
			}
			if (nr.shared && boxed) {
				call.add((Variable) Objects.requireNonNull(value));
			}
			if (nr.shared) {
				regs[nr.index] = boxed ? value : new Variable(value);
			}
			else {
				regs[nr.index] = boxed ? ((Variable) Objects.requireNonNull(value)).get() : value;
			}
		}

		for (DebugInfo.Register nr : np.registers) {
			if (nr.origin == null) {
				continue;
			}
			Integer from = byOrigin.get(nr.origin);
			if (from != null && from < old.length) {
				regs[nr.index] = old[from];
			}
			else if (nr.origin.kind() == Origin.Kind.TABLE) {
				// a table constructor new around the place: an empty table, never nil
				regs[nr.index] = tableFactory.newTable();
			}
		}
		if (generation != null && !newLocals.isEmpty()) {
			Declarations.NewLocals nls = generation.newLocals(call);
			for (Map.Entry<Position, Integer> e : newLocals.entrySet()) {
				if (regs[e.getValue()] instanceof Variable) {
					regs[e.getValue()] = nls.variable(e.getKey());
				}
			}
		}
		return regs;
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
		DebugInfo info = top != null ? DebugInfo.of(top.resumable.getClass()) : null;
		if (info == null) {
			return result;
		}
		for (DebugInfo.Point p : info.points()) {
			if (p.kind == DebugInfo.Kind.STATEMENT && p.line == line && !result.contains(p.column)) {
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
		DebugInfo info = DebugInfo.of(f.resumable.getClass());
		if (info == null || !(f.savedState instanceof DefaultSavedState)) {
			return false;
		}
		DefaultSavedState state = (DefaultSavedState) f.savedState;
		DebugInfo.Point p = info.point(state.resumptionPoint());
		if (p == null) {
			return false;
		}
		DebugInfo.Point to = null;
		for (DebugInfo.Point q : info.points()) {
			if (q.kind == DebugInfo.Kind.STATEMENT && q.line == line
					&& (column <= 0 || q.column == column) && (to == null || q.column < to.column)) {
				to = q;
			}
		}
		if (to == null) {
			return false;
		}
		FunctionInfo fn = FunctionInfo.of(f.resumable.getClass());
		@Nullable Object[] regs = registers(p, state.registers(), fn, to, fn, IDENTITY, null,
				new HashMap<Position, Integer>());
		// (a frame above, of a deleted function, is dropped: the call is over)
		if (!co.replacePausedFrame(f, new ResumeInfo(f.resumable,
				new DefaultSavedState(to.state, regs)), true)) {
			return false;
		}
		co.stoppedError = null;
		return true;
	}

	// ---------------------------------------------------------------- versions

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
		private final FunctionInfo newFn;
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
			FunctionInfo oldFn = Objects.requireNonNull(FunctionInfo.of(old));
			this.newFn = Objects.requireNonNull(FunctionInfo.of(next));
			from = new Field[newFn.upvalues.size()];
			boolean[] taken = new boolean[oldFn.upvalues.size()];
			for (int i = 0; i < from.length; i++) {
				LocalInfo nl = newFn.upvalues.get(i).local;
				int match = -1;
				// the same declaration (also renamed)
				if (nl.position().isKnown()) {
					for (int j = 0; j < oldFn.upvalues.size() && match < 0; j++) {
						if (!taken[j]
								&& oldFn.upvalues.get(j).local.position().map(positions).equals(nl.position())) {
							match = j;
						}
					}
				}
				// else by name (_ENV too)
				for (int j = 0; j < oldFn.upvalues.size() && match < 0; j++) {
					if (!taken[j] && oldFn.upvalues.get(j).local.name().equals(nl.name())) {
						match = j;
					}
				}
				if (match >= 0) {
					taken[match] = true;
					from[i] = field(old, oldFn.upvalues.get(match).field);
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
				FunctionInfo.Upvalue u = newFn.upvalues.get(i);
				if (from[i] == null && !u.isKept() && !u.local.name().equals("_ENV")) {
					result.add(new NewUpvalue(newFn, u.local));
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
			Position position = newFn.upvalues.get(index).local.position();
			if (position.isKnown()) {
				for (Class<?> c : outer) {
					DebugInfo info = DebugInfo.of(c);
					if (info != null && info.locals().contains(position)) {
						List<Variable> call = new ArrayList<>();
						for (int i = 0; i < from.length; i++) {
							Field f = from[i];
							Object v = f != null ? f.get(old) : null;
							if (v instanceof Variable
									&& info.locals().contains(newFn.upvalues.get(i).local.position())) {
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
