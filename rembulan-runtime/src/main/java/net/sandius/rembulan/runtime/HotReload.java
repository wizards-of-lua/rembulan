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
import net.sandius.rembulan.exec.Continuation;
import net.sandius.rembulan.exec.InvalidContinuationException;
import net.sandius.rembulan.impl.DefaultTable;
import net.sandius.rembulan.util.Cons;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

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
		if (isSwapped(oldMain)) {
			throw new IllegalStateException("already swapped: " + oldMain.getName());
		}
		VersionMatcher matcher = new VersionMatcher(oldMain, newMain, positions);
		Declarations.Generation g = new Declarations.Generation();
		for (Map.Entry<Class<?>, Class<?>> e : matcher.pairs().entrySet()) {
			Swap swap = new Swap(e.getKey(), e.getValue(), positions, g, matcher.outer(e.getValue()));
			Swap.set(e.getKey(), swap);
			g.newUpvalues.addAll(swap.newUpvalues());
		}
		for (Class<?> c : matcher.deleted()) {
			Swap.delete(c);
		}
		generation++;
		g.newUpvalues.sort(Comparator.comparingInt((NewUpvalue u) -> u.line)
				.thenComparing(u -> u.name));
		return new Result(matcher.pairs().size(), matcher.deleted().size(), g.newUpvalues);
	}

	/**
	 * Returns whether a function's class has been given a newer version (or was not found in
	 * it): code that reloads a chunk swaps only the newest version.
	 *
	 * @param type  the class of a function
	 * @return  {@code true} if it has been swapped
	 */
	public static boolean isSwapped(Class<?> type) {
		return Swap.of(type) != null || Swap.isDeleted(type);
	}

	/**
	 * Returns whether a function's class was compiled with debug hooks, so that it can be
	 * swapped.
	 *
	 * @param type  the class of a function
	 * @return  {@code true} if it can be swapped
	 */
	public static boolean isSwappable(Class<?> type) {
		return FunctionInfo.of(type) != null && Swap.isSwappable(type);
	}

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
		if (next == null || Swap.isDeleted(next.getClass())) {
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
		while (f != null && (s = Swap.of(f.getClass())) != null) {
			f = s.next(f);
		}
		return f;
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
		return FrameJumper.targets(continuation, line);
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
		return FrameJumper.jump(continuation, line, column);
	}

}
