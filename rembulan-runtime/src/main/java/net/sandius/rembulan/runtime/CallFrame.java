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

import net.sandius.rembulan.util.Cons;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * A call that waits on the heap, as {@code debug.getinfo} and {@code debug.traceback} see it:
 * the calls of a coroutine that isn't running, and of the running coroutine the calls that wait
 * for the running function, which are all of them after {@link ExecutionContext#unwind()}.
 */
public final class CallFrame {

	/** The function of the call. */
	public final LuaFunction function;
	/** The state it goes on with, as its {@link Resumable#resume} gets it. */
	public final @Nullable Object state;
	/** The chunk of a function compiled from Lua; {@code null} for a function written in Java. */
	public final String chunkName;
	/** The line of the call it waits for; -1 if not known (a function written in Java). */
	public final int line;

	private CallFrame(LuaFunction function, @Nullable Object state, String chunkName, int line) {
		this.function = function;
		this.state = state;
		this.chunkName = chunkName;
		this.line = line;
	}

	@Override
	public String toString() {
		return chunkName != null ? chunkName + ":" + line : function.getClass().getName();
	}

	/**
	 * Returns the calls of the running coroutine that wait for the running function, the
	 * innermost first. After {@link ExecutionContext#unwind()}, these are all of its calls but
	 * the running one; else only those that a pause or yield has left waiting.
	 *
	 * @param context  the execution context of the running function, must not be {@code null}
	 * @return  the calls; empty if {@code context} keeps none
	 *
	 * @throws NullPointerException  if {@code context} is {@code null}
	 */
	public static List<CallFrame> callers(ExecutionContext context) {
		Objects.requireNonNull(context);
		return context instanceof Call.Resumer
				? framesOf(((Call.Resumer) context).waitingFrames())
				: Collections.<CallFrame>emptyList();
	}

	/**
	 * Returns the calls of a coroutine that isn't running, the innermost first: of a suspended
	 * coroutine down from the {@code coroutine.yield} it waits in, of a coroutine that resumed
	 * another one down from its {@code coroutine.resume}.
	 *
	 * @param coroutine  the coroutine, must not be {@code null}
	 * @return  the calls; empty for a running or dead coroutine (see {@link #errorOf(Coroutine)})
	 *
	 * @throws NullPointerException  if {@code coroutine} is {@code null}
	 */
	public static List<CallFrame> of(Coroutine coroutine) {
		return framesOf(coroutine.pausedCallStack());
	}

	/**
	 * Returns the error that a coroutine died of. As in Lua, a coroutine that died of an error
	 * keeps the calls it had then: those in the stack trace of the error, down to the start of
	 * the coroutine, then those that waited for them ({@link SuspendedCallers}). The functions
	 * compiled from Lua among them are usually in the class loader of its body
	 * ({@link #bodyOf(Coroutine)}).
	 *
	 * @param coroutine  the coroutine, must not be {@code null}
	 * @return  the error; {@code null} if the coroutine isn't dead, or ended without an error
	 *
	 * @throws NullPointerException  if {@code coroutine} is {@code null}
	 */
	public static @Nullable Throwable errorOf(Coroutine coroutine) {
		return coroutine.error();
	}

	/**
	 * Returns the function that a coroutine runs, the one it was created with.
	 *
	 * @param coroutine  the coroutine, must not be {@code null}
	 * @return  its function
	 *
	 * @throws NullPointerException  if {@code coroutine} is {@code null}
	 */
	public static @Nullable Object bodyOf(Coroutine coroutine) {
		return coroutine.body();
	}

	private static List<CallFrame> framesOf(@Nullable Cons<ResumeInfo> stack) {
		List<CallFrame> result = new ArrayList<>();
		for (Cons<ResumeInfo> cs = stack; cs != null; cs = cs.cdr) {
			ResumeInfo ri = cs.car;
			// not: what starts a coroutine, the runtime's own steps, a deleted function
			if (ri.resumable instanceof LuaFunction && !FrameMover.returnsNothing(ri)) {
				StackTraceElement elem = SuspendedCallers.elementOf(ri);
				result.add(new CallFrame((LuaFunction) ri.resumable, ri.savedState,
						elem.getFileName(), elem.getLineNumber()));
			}
		}
		return result;
	}

}
