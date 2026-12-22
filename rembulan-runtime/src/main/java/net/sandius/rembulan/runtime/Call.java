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

import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.exec.CallEventHandler;
import net.sandius.rembulan.exec.Continuation;
import net.sandius.rembulan.exec.InvalidContinuationException;
import net.sandius.rembulan.exec.OneShotContinuation;
import net.sandius.rembulan.impl.AbstractStateContext;
import net.sandius.rembulan.util.Cons;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Iterator;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * An object representing a (potentially paused) Lua function call.
 */
class Call {

	private final StateContext stateContext;
	private final ReturnBuffer returnBuffer;

	private Cons<Coroutine> coroutineStack;

	// the last error a debugger was asked about: not asked again, nor one it caused, while it
	// leaves the functions and coroutines it passes
	private @Nullable Throwable askedError;

	/**
	 * The most coroutines in {@link #coroutineStack}, as PUC-Lua's limit of nested C calls
	 * ({@code LUAI_MAXCCALLS}).
	 */
	private static final int MAX_COROUTINE_NESTING = 200;

	/**
	 * The most calls that may wait in the running coroutine ({@link Resumer#callStack}). After a
	 * pause or a yield, the calls wait there, on the heap, and not on the Java stack, whose
	 * overflow ends an endless recursion otherwise: without a limit, one that pauses would grow
	 * until the heap is used up. PUC-Lua limits its Lua stack ({@code LUAI_MAXSTACK}, 1,000,000
	 * slots), which holds 77,000 to 1,000,000 calls, by the size of their frames.
	 */
	private static final int MAX_WAITING_CALLS = 200_000;

	private final AtomicInteger currentVersion;

	private static final int VERSION_RUNNING = 0;
	private static final int VERSION_TERMINATED = 1;

	private Call(
			StateContext stateContext,
			ReturnBuffer returnBuffer,
			Coroutine mainCoroutine) {

		this.stateContext = Objects.requireNonNull(stateContext);
		this.returnBuffer = Objects.requireNonNull(returnBuffer);

		this.coroutineStack = new Cons<>(Objects.requireNonNull(mainCoroutine));

		int startingVersion = newPausedVersion(0);
		this.currentVersion = new AtomicInteger(startingVersion);
	}

	/**
	 * Constructs a new {@code Call} object representing the call to the object {@code fn}
	 * with the arguments stored in {@code args}, in the context of the Lua state {@code state}.
	 *
	 * <p>The call will be initialised in the {@link State#PAUSED paused state}.</p>
	 *
	 * @param stateContext  state context used by the call, must not be {@code null}
	 * @param returnBufferFactory  return buffer factory used by the call, must not be {@code null}
	 * @param fn  the call target, may be any value
	 * @param args  the array of call arguments, must not be {@code null}
	 * @return  a new {@code Call} object
	 *
	 * @throws NullPointerException  if {@code stateContext}, {@code returnBufferFactory}
	 *                               or {@code args} is {@code null}
	 */
	public static Call init(
			StateContext stateContext,
			ReturnBufferFactory returnBufferFactory,
			@Nullable Object fn,
			@Nullable Object... args) {

		ReturnBuffer returnBuffer = returnBufferFactory.newInstance();
		Coroutine c = new Coroutine(fn);
		returnBuffer.setToContentsOf(args);
		return new Call(stateContext, returnBuffer, c);
	}

	/**
	 * An enum representing the state of the call.
	 */
	public enum State {

		/**
		 * Paused state. When a call is in a paused state, it can be resumed, and it has
		 * a current continuation accessible using {@link #getCurrentContinuation()}.
		 *
		 */
		PAUSED,

		/**
		 * Running state. The call is currently executing.
		 */
		RUNNING,

		/**
		 * Terminated state. The call has terminated.
		 */
		TERMINATED

	}

	private static int newPausedVersion(int oldVersion) {
		int v;
		Random versionSource = ThreadLocalRandom.current();
		do {
			v = versionSource.nextInt();
		} while (!isPaused(v) || v == oldVersion);
		return v;
	}

	private static boolean isPaused(int version) {
		return version != VERSION_RUNNING
				&& version != VERSION_TERMINATED;
	}

	private static State versionToState(int version) {
		switch (version) {
			case VERSION_RUNNING:    return State.RUNNING;
			case VERSION_TERMINATED: return State.TERMINATED;
			default:                 return State.PAUSED;
		}
	}

	/**
	 * Returns the current state of the call.
	 *
	 * @return  the state of the call
	 */
	public State getState() {
		return versionToState(currentVersion.get());
	}

	/**
	 * The coroutines of the call that {@code continuation} continues, the running one first, for
	 * {@link DebugFrame} and {@link HotReload}; {@code null} if it isn't a continuation of a call.
	 *
	 * @throws NullPointerException  if {@code continuation} is {@code null}
	 * @throws InvalidContinuationException  if the call is not paused at {@code continuation}
	 *                                       (it has gone on since)
	 */
	static @Nullable Cons<Coroutine> coroutinesOf(Continuation continuation) {
		Objects.requireNonNull(continuation);
		if (!(continuation instanceof CallContinuation)) {
			return null;
		}
		CallContinuation c = (CallContinuation) continuation;
		if (!c.isCurrent()) {
			throw new InvalidContinuationException("Cannot look into call: not paused at this continuation");
		}
		return c.outer().coroutineStack;
	}

	private class CallContinuation implements OneShotContinuation {

		private final int version;

		private CallContinuation(int version) {
			this.version = version;
		}

		private Call outer() {
			return Call.this;
		}

		@Override
		public boolean equals(@Nullable Object o) {
			if (this == o) return true;
			if (o == null || getClass() != o.getClass()) return false;

			CallContinuation that = (CallContinuation) o;

			return this.version == that.version && this.outer().equals(that.outer());
		}

		@Override
		public int hashCode() {
			int result = outer().hashCode();
			result = 31 * result + version;
			return result;
		}

		@Override
		public Object callIdentifier() {
			return outer();
		}

		@Override
		public void resume(CallEventHandler handler, SchedulingContext schedulingContext) {
			Call.this.resume(handler, schedulingContext, version);
		}

		@Override
		public boolean isCurrent() {
			return this.version == Call.this.currentVersion.get();
		}

	}

	/**
	 * Returns the current continuation of this call.
	 *
	 * <p>The call must be in the paused state; otherwise, an {@link IllegalStateException} is
	 * thrown.</p>
	 *
	 * @return  the current continuation of the call
	 *
	 * @throws IllegalStateException  if this call is not in the paused state
	 */
	public OneShotContinuation getCurrentContinuation() {
		int version = currentVersion.get();

		if (!isPaused(version)) {
			State s = versionToState(version);
			throw new IllegalStateException("Cannot get continuation of a " + s + " call");
		}
		else {
			return new CallContinuation(version);
		}
	}

	private void resume(CallEventHandler handler, SchedulingContext schedulingContext, int version) {
		Objects.requireNonNull(handler);
		Objects.requireNonNull(schedulingContext);

		if (version == VERSION_RUNNING || version == VERSION_TERMINATED) {
			throw new IllegalArgumentException("Illegal version: " + version);
		}

		// claim this version
		if (!currentVersion.compareAndSet(version, VERSION_RUNNING)) {
			throw new InvalidContinuationException("Cannot resume call: not in the expected state (0x"
					+ Integer.toHexString(version) + ")");
		}

		int newVersion = VERSION_TERMINATED;
		ResumeResult rr = null;
		OneShotContinuation cont = null;
		try {
			Resumer resumer = new Resumer(schedulingContext);
			rr = resumer.resume();
			assert (rr != null);
			if (rr.pause || rr.asyncTask != null) {
				newVersion = newPausedVersion(version);
				cont = new CallContinuation(newVersion);
			}
		}
		finally {
			int old = currentVersion.getAndSet(newVersion);
			assert (old == VERSION_RUNNING);
		}

		assert (rr != null);

		rr.fire(handler, this, cont);
	}

	private static class ControlPayload extends ControlThrowablePayload {

		private final boolean preempted;
		private final @Nullable Coroutine target;
		private final @Nullable Object @Nullable [] values;
		private final @Nullable AsyncTask task;

		private ControlPayload(boolean preempted, @Nullable Coroutine target, @Nullable Object @Nullable [] values, @Nullable AsyncTask task) {
			if ((preempted && target == null && values == null && task == null)
					|| (!preempted && values != null && task == null)
					|| (!preempted && target == null && values == null && task != null)) {

				this.preempted = preempted;
				this.target = target;
				this.values = values;
				this.task = task;
			}
			else {
				throw new IllegalArgumentException("Illegal arguments: ("
						+ preempted + ", " + target + ", " + Arrays.toString(values) + ", " + task + ")");
			}
		}

		@Override
		public void accept(ControlThrowablePayload.Visitor visitor) {
			if (preempted) visitor.preempted();
			else if (target != null && values != null) visitor.coroutineResume(target, values);
			else if (target == null && values != null) visitor.coroutineYield(values);
			else if (task != null) visitor.async(task);
			else throw new AssertionError();
		}

	}

	private static final ControlPayload PAUSED_PAYLOAD = new ControlPayload(true, null, null, null);

	/** The payload of {@link Resumer#unwind()}. */
	private static final ControlThrowablePayload UNWOUND_PAYLOAD = new ControlThrowablePayload() {
		@Override
		void accept(Visitor visitor) {
			visitor.unwound();
		}
	};

	private static final class ResumeResult {

		private final boolean pause;
		private final @Nullable Object @Nullable [] values;
		private final @Nullable Throwable error;
		private final @Nullable AsyncTask asyncTask;

		private ResumeResult(boolean pause, @Nullable Object @Nullable [] values, @Nullable Throwable error, @Nullable AsyncTask asyncTask) {
			// validate: at most one may be true/non-null
			if ((pause && (values == null && error == null && asyncTask == null))
					|| (values != null && (!pause && error == null && asyncTask == null))
					|| (error != null && (!pause && values == null && asyncTask == null))
					|| (asyncTask != null && (!pause && values == null && error == null))) {
				this.pause = pause;
				this.values = values;
				this.error = error;
				this.asyncTask = asyncTask;
			}
			else {
				throw new IllegalArgumentException("Illegal arguments: ("
						+ pause + ", " + Arrays.toString(values) + ", " + error + ", " + asyncTask + ")");
			}
		}

		void fire(CallEventHandler handler, Call c, @Nullable Continuation cont) {
			if (pause) {
				assert (cont != null);
				handler.paused(c, cont);
			}
			else if (values != null) {
				handler.returned(c, values);
			}
			else if (error != null) {
				handler.failed(c, error);
			}
			else if (asyncTask != null) {
				assert (cont != null);
				handler.async(c, cont, asyncTask);
			}
			else {
				throw new AssertionError();
			}
		}

	}

	private static final ResumeResult PAUSE_RESULT = new ResumeResult(true, null, null, null);

	class Resumer extends AbstractStateContext implements ExecutionContext, ControlThrowablePayload.Visitor {

		private final SchedulingContext schedulingContext;

		private @Nullable ResumeResult result;
		private @Nullable Throwable error;
		private @Nullable Cons<ResumeInfo> callStack;

		Resumer(SchedulingContext schedulingContext) {
			super(stateContext);
			this.schedulingContext = Objects.requireNonNull(schedulingContext);
			this.result = null;
			this.error = null;
		}

		@Override
		public ReturnBuffer getReturnBuffer() {
			return returnBuffer;
		}

		@Override
		public Coroutine getCurrentCoroutine() {
			return coroutineStack.car;
		}

		@Override
		public Coroutine newCoroutine(LuaFunction function) {
			return new Coroutine(Objects.requireNonNull(function));
		}

		@Override
		public boolean isInMainCoroutine() {
			return coroutineStack.cdr != null;
		}

		@Override
		public Coroutine.Status getCoroutineStatus(Coroutine coroutine) {
			return coroutine.getStatus();
		}

		@Override
		public void resume(Coroutine coroutine, @Nullable Object[] args) throws UnresolvedControlThrowable {
			Objects.requireNonNull(coroutine);
			throw new UnresolvedControlThrowable(new ControlPayload(
					false, Objects.requireNonNull(coroutine), Objects.requireNonNull(args), null));
		}

		@Override
		public void yield(@Nullable Object[] args) throws UnresolvedControlThrowable {
			throw new UnresolvedControlThrowable(new ControlPayload(
					false, null, Objects.requireNonNull(args), null));
		}

		@Override
		public void resumeAfter(AsyncTask task) throws UnresolvedControlThrowable {
			throw new UnresolvedControlThrowable(new ControlPayload(
					false, null, null, Objects.requireNonNull(task)));
		}

		@Override
		public void registerTicks(int ticks) {
			schedulingContext.registerTicks(ticks);
		}

		@Override
		public void registerTicksUnpausable(int ticks) {
			schedulingContext.registerTicksUnpausable(ticks);
		}

		@Override
		public void lineHook(String chunkName, int line) {
			schedulingContext.lineHook(chunkName, line, debugDepth());
		}

		/** The depth for the hooks: see {@link SchedulingContext#lineHook(String, int, int)}. */
		private int debugDepth() {
			int depth = 0;
			for (Cons<Coroutine> cs = coroutineStack; cs != null; cs = cs.cdr) {
				depth += cs.car.debugDepth;
			}
			return depth;
		}

		@Override
		public void afterCallHook(String chunkName, int line) {
			schedulingContext.afterCallHook(chunkName, line, debugDepth());
		}

		@Override
		public void callHook() {
			coroutineStack.car.debugDepth += 1;
		}

		@Override
		public void returnHook() {
			Coroutine c = coroutineStack.car;
			if (c.debugDepth > 0) {
				c.debugDepth -= 1;
			}
		}

		@Override
		public boolean errorHook(Throwable error) {
			for (Throwable t = error; t != null; t = t.getCause()) {
				if (t == askedError) {
					return false;
				}
			}
			askedError = error;
			if (schedulingContext.errorHook(error, isProtected())) {
				coroutineStack.car.stoppedError = error;
				return true;
			}
			return false;
		}

		// a protected call that runs, or that waits for the running code, in this coroutine or in
		// one that waits for it
		private boolean isProtected() {
			for (Cons<Coroutine> cs = coroutineStack; cs != null; cs = cs.cdr) {
				if (cs.car.protectedCalls > 0) {
					return true;
				}
				Cons<ResumeInfo> frames = cs == coroutineStack ? callStack : cs.car.pausedCallStack();
				for (; frames != null; frames = frames.cdr) {
					Resumable r = frames.car.resumable;
					if (r instanceof ProtectedResumable && ((ProtectedResumable) r).catchesErrors()) {
						return true;
					}
				}
			}
			return false;
		}

		@Override
		public @Nullable Throwable errorResumed() {
			Coroutine c = coroutineStack.car;
			Throwable error = c.stoppedError;
			c.stoppedError = null;
			return error;
		}

		@Override
		public void protectedCallStarts() {
			coroutineStack.car.protectedCalls += 1;
		}

		@Override
		public void protectedCallEnds() {
			coroutineStack.car.protectedCalls -= 1;
		}

		@Override
		public void pauseIfRequested() throws UnresolvedControlThrowable {
			if (schedulingContext.shouldPause()) {
				pause();
			}
		}

		@Override
		public void pause() throws UnresolvedControlThrowable {
			throw new UnresolvedControlThrowable(PAUSED_PAYLOAD);
		}

		@Override
		public void unwind() throws UnresolvedControlThrowable {
			throw new UnresolvedControlThrowable(UNWOUND_PAYLOAD);
		}

		@Override
		public void preempted() {
			result = PAUSE_RESULT;
		}

		@Override
		public void unwound() {
			// the calls are in callStack: the loop goes on with them
		}

		/** The calls of the current coroutine that wait for the running one, the innermost first. */
		@Nullable Cons<ResumeInfo> waitingFrames() {
			return callStack;
		}

		@Override
		public void coroutineYield(@Nullable Object[] values) {
			assert (coroutineStack != null);

			if (coroutineStack.cdr == null) {
				error = Errors.illegalYieldAttempt();
			}
			else {
				Coroutine top = coroutineStack.car;
				Coroutine prev = coroutineStack.cdr.car;

				boolean yielded = false;
				try {
					callStack = Coroutine._yield(prev, top, callStack);
					yielded = true;
				}
				catch (IllegalCoroutineStateException ex) {
					error = ex;
				}

				if (yielded) {
					coroutineStack = coroutineStack.cdr;
					getReturnBuffer().setToContentsOf(values);
				}
			}
		}

		public void coroutineReturn() {
			assert (coroutineStack != null);

			if (coroutineStack.cdr == null) {
				// this was the main coroutine
				if (error == null) {
					@Nullable Object[] values = getReturnBuffer().getAsArray();
					result = new ResumeResult(false, values, null, null);
				}
				else {
					SuspendedCallers.settle(error);  // the callers it passed are complete
					result = new ResumeResult(false, null, error, null);
				}
			}
			else {
				// an implicit yield
				Coroutine top = coroutineStack.car;
				Coroutine prev = coroutineStack.cdr.car;

				boolean yielded = false;
				try {
					callStack = Coroutine._return(prev, top, error);
					yielded = true;
				}
				catch (IllegalCoroutineStateException ex) {
					error = ex;
				}

				if (yielded) {
					coroutineStack = coroutineStack.cdr;
				}
			}
		}

		@Override
		public void coroutineResume(Coroutine target, @Nullable Object[] values) {
			assert (coroutineStack != null);

			Coroutine prev = coroutineStack.car;

			boolean resumed = false;
			if (Cons.length(coroutineStack) >= MAX_COROUTINE_NESTING) {
				// the stack is on the heap: without a limit, it would grow until the heap is used up
				error = Errors.cStackOverflow();
			}
			else {
				try {
					callStack = Coroutine._resume(prev, target, Objects.requireNonNull(callStack));
					resumed = true;
				}
				catch (IllegalCoroutineStateException ex) {
					error = ex;
				}
			}

			if (resumed) {
				coroutineStack = new Cons<>(target, coroutineStack);
				getReturnBuffer().setToContentsOf(values);
			}
		}

		@Override
		public void async(AsyncTask task) {
			result = new ResumeResult(false, null, null, task);
		}

		private void saveFrames(ResolvedControlThrowable ct) {
			Iterator<ResumeInfo> it = ct.frames();
			while (it.hasNext()) {
				callStack = new Cons<>(it.next(), callStack);
			}
		}

		private void continueCurrentCoroutine() {
			while (callStack != null) {
				ResumeInfo top = callStack.car;
				callStack = callStack.cdr;

				try {
					if (top.resume(this, error)) {
						error = null;  // top was run
					}
					else {
						// top waited for the call that failed: no longer in the Java stack of the error
						SuspendedCallers.add(Objects.requireNonNull(error), top);
					}
				}
				catch (ResolvedControlThrowable ct) {
					// top went on: it has taken the error, if there was one
					error = null;
					saveFrames(ct);
					if (Cons.length(callStack) > MAX_WAITING_CALLS) {
						// endless recursion that pauses: the innermost call raises the error, and
						// the pause, yield or resume doesn't take place
						error = Errors.stackOverflow();
						continue;
					}
					ct.payload().accept(this);
					return;
				}
				catch (Exception ex) {
					// unhandled exception: will try finding a handler in the next iteration
					error = ex;
				}
				catch (StackOverflowError ex) {
					// endless recursion: a Lua error, which a handler may catch as well
					error = Errors.stackOverflow();
				}
			}

			assert (callStack == null);

			coroutineReturn();
		}

		ResumeResult resume() {
			try {
				callStack = coroutineStack.car.unpause();
				do {
					continueCurrentCoroutine();
				} while (result == null);

				return result;
			}
			finally {
				if (coroutineStack != null) {
					coroutineStack.car.pause(callStack);
				}
			}
		}

	}

}
