/*
 * Copyright 2016 Miroslav Janíček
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

import net.sandius.rembulan.Ordering;
import net.sandius.rembulan.util.Cons;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A Lua coroutine.
 *
 * <p>This class does not expose any public API; to manipulate {@code Coroutine} objects,
 * use the following methods in {@link ExecutionContext}:</p>
 * <ul>
 *     <li>to create a new coroutine, use {@link ExecutionContext#newCoroutine(LuaFunction)};</li>
 *     <li>to get coroutine status, use {@link ExecutionContext#getCoroutineStatus(Coroutine)};</li>
 *     <li>to resume a coroutine, use {@link ExecutionContext#resume(Coroutine, Object[])};</li>
 *     <li>to yield from a coroutine, use {@link ExecutionContext#yield(Object[])}.</li>
 * </ul>
 *
 * <p><b>Note on equality:</b> according to §3.4.4 of the Lua Reference Manual,
 * coroutines {@code a} and {@code b} are expected to be equal if and only if they are
 * the same object. However, {@link Ordering#isRawEqual(Object, Object)} compares
 * coroutines using {@link Object#equals(Object)}. <b>Exercise caution when overriding
 * {@code equals()}.</b></p>
 */
public final class Coroutine {

	// paused call stack: up-to-date only iff coroutine is not running
	private @Nullable Cons<ResumeInfo> callStack;
	private Status status;

	/** The function it runs. */
	private final @Nullable Object body;
	/** The error it died of; {@code null} if it hasn't. */
	private @Nullable Throwable error;

	/**
	 * The number of functions compiled with debug hooks that run in this coroutine (see
	 * {@link ExecutionContext#callHook()}); only the thread that runs the coroutine uses it.
	 */
	int debugDepth;

	// the protected calls running in it (ExecutionContext.protectedCallStarts()); only its
	// thread uses it
	int protectedCalls;

	// the error the innermost frame stopped at: raised again when it is resumed there; null
	// after a jump or a hot reload
	@Nullable Throwable stoppedError;

	/** The hot reloads ({@link HotReload}) that {@link #callStack} has been rebuilt for. */
	private int generation = HotReload.generation;

	/**
	 * Rebuilds the paused call stack in the newest versions of its functions after a hot
	 * reload ({@link HotReload}).
	 *
	 * @return  {@code true} if it changed
	 */
	synchronized boolean refresh() {
		return refresh(null);
	}

	// report (if any) gets what the declarations a rebuild ran did
	synchronized boolean refresh(Declarations.@Nullable Report report) {
		int g = HotReload.generation;
		if (generation == g || callStack == null) {
			generation = g;
			return false;
		}
		generation = g;
		Cons<ResumeInfo> rebuilt = new FrameMover(report).move(this, callStack);
		boolean changed = rebuilt != callStack;
		if (changed) {
			// the frames go on in the new code, without the error (the statement runs again)
			stoppedError = null;
		}
		callStack = rebuilt;
		return changed;
	}

	/** The paused call stack, the innermost frame first, for {@link DebugFrame}. */
	synchronized @Nullable Cons<ResumeInfo> pausedCallStack() {
		return callStack;
	}

	/**
	 * Replaces a frame of the paused call stack (a debugger changed a local variable).
	 *
	 * @return  {@code false} if {@code frame} isn't on the stack
	 */
	boolean replacePausedFrame(ResumeInfo frame, ResumeInfo replacement) {
		return replacePausedFrame(frame, replacement, false);
	}

	/**
	 * Like {@link #replacePausedFrame(ResumeInfo, ResumeInfo)}; if {@code dropAbove}, the frames
	 * above it are dropped.
	 */
	synchronized boolean replacePausedFrame(ResumeInfo frame, ResumeInfo replacement, boolean dropAbove) {
		List<ResumeInfo> above = new ArrayList<>();
		for (Cons<ResumeInfo> cs = callStack; cs != null; cs = cs.cdr) {
			if (cs.car == frame) {
				Cons<ResumeInfo> result = new Cons<>(replacement, cs.cdr);
				for (int i = above.size() - 1; i >= 0 && !dropAbove; i--) {
					result = new Cons<>(above.get(i), result);
				}
				callStack = result;
				return true;
			}
			above.add(cs.car);
		}
		return false;
	}

	Coroutine(@Nullable Object body) {
		this.callStack = new Cons<>(new ResumeInfo(BootstrapResumable.INSTANCE, body));
		this.status = Status.SUSPENDED;
		this.body = body;
	}

	/** The function it runs, for {@link CallFrame}. */
	@Nullable Object body() {
		return body;
	}

	/** The error it died of, which keeps the calls it had then, for {@link CallFrame}. */
	synchronized @Nullable Throwable error() {
		return error;
	}

	/** Whether a frame is the one a coroutine starts with, which calls its body. */
	static boolean isBootstrap(ResumeInfo frame) {
		return frame.resumable == BootstrapResumable.INSTANCE;
	}

	/**
	 * Coroutine status.
	 */
	public enum Status {

		/**
		 * The status of a <i>suspended</i> coroutine, i.e., a coroutine that may be resumed.
		 */
		SUSPENDED,

		/**
		 * The status of a <i>running</i> coroutine, i.e., a coroutine that is currently executing.
		 */
		RUNNING,

		/**
		 * The status of a coroutine that is resuming another coroutine.
		 */
		NORMAL,

		/**
		 * The status of a <i>dead</i> coroutine, i.e., a coroutine that has finished execution.
		 */
		DEAD
	}

	synchronized Status getStatus() {
		return status;
	}

	private static class BootstrapResumable implements Resumable {

		static final BootstrapResumable INSTANCE = new BootstrapResumable();

		@Override
		public void resume(ExecutionContext context, @Nullable Object target) throws ResolvedControlThrowable {
			try {
				Dispatch.call(context, target, context.getReturnBuffer().getAsArray());
			}
			catch (UnresolvedControlThrowable ct) {
				throw ct.resolve();
			}
		}

	}

	// (RUNNING, SUSPENDED) -> (NORMAL, RUNNING)
	static @Nullable Cons<ResumeInfo> _resume(final Coroutine a, final Coroutine b, Cons<ResumeInfo> cs) {
		Objects.requireNonNull(a);
		Objects.requireNonNull(b);
		Objects.requireNonNull(cs);

		synchronized (a) {
			if (a.status == Status.RUNNING) {
				synchronized (b) {
					if (b.status == Status.SUSPENDED) {
						b.refresh();
						Cons<ResumeInfo> result = b.callStack;
						a.callStack = cs;
						b.callStack = null;
						a.status = Status.NORMAL;
						b.status = Status.RUNNING;
						return result;
					}
					else {
						if (b.status == Status.DEAD) {
							throw Errors.resumeDeadCoroutine();
						}
						else {
							throw Errors.resumeNonSuspendedCoroutine();
						}
					}
				}
			}
			else {
				throw new IllegalStateException("resuming coroutine not in running state");
			}
		}
	}

	// (NORMAL, RUNNING) -> (RUNNING, SUSPENDED)
	static @Nullable Cons<ResumeInfo> _yield(final Coroutine a, final Coroutine b, @Nullable Cons<ResumeInfo> cs) {
		synchronized (a) {
			if (a.status == Status.NORMAL) {
				synchronized (b) {
					if (b.status == Status.RUNNING) {
						a.refresh();
						Cons<ResumeInfo> result = a.callStack;
						a.callStack = null;
						b.callStack = cs;
						a.status = Status.RUNNING;
						b.status = b.callStack != null ? Status.SUSPENDED : Status.DEAD;
						return result;
					}
					else {
						throw new IllegalCoroutineStateException("yielding coroutine not in running state");
					}
				}
			}
			else {
				throw new IllegalCoroutineStateException("yielding coroutine not in normal state");
			}
		}
	}

	// (NORMAL, RUNNING) -> (RUNNING, DEAD)
	static @Nullable Cons<ResumeInfo> _return(Coroutine a, Coroutine b, @Nullable Throwable error) {
		Cons<ResumeInfo> result = _yield(a, b, null);
		synchronized (b) {
			b.error = error;
		}
		return result;
	}

	synchronized @Nullable Cons<ResumeInfo> unpause() {
		// TODO: check status?
		status = Status.RUNNING;
		refresh();
		Cons<ResumeInfo> result = callStack;
		callStack = null;
		return result;
	}

	synchronized void pause(@Nullable Cons<ResumeInfo> callStack) {
		// TODO: check status?
		this.callStack = callStack;
	}

}
