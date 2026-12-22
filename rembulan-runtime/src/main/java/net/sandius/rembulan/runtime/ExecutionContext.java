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
import org.jspecify.annotations.Nullable;

/**
 * An interface to the execution context of a Lua call.
 *
 * <p>This is the interface to the runtime environment in which Lua calls are executed,
 * providing the mechanisms for
 * including coroutine switching and the (optional) cooperative scheduler.</p>
 *
 * <p><b>Note</b>: Lua functions are <b>not</b> guaranteed to receive the same
 * {@code ExecutionContext} instance between an invoke and a subsequent resume.
 * Functions should therefore not retain the reference to the {@code ExecutionContext}
 * that outlives an {@code invoke} or {@code resume}.</p>
 *
 * <p><b>Note</b>: The behaviour of the methods in this interface is <i>undefined</i> when
 * invoked outside a Lua function invoke/resume.</p>
 */
public interface ExecutionContext extends StateContext {

	/**
	 * Returns the return buffer used in this execution context.
	 *
	 * <p>This is the mechanism by which Lua functions may return values (see e.g.
	 * {@link ReturnBuffer#setToContentsOf(Object[])}), or indicate that the return
	 * value is the result of a tail call (by e.g.
	 * {@link ReturnBuffer#setToCallWithContentsOf(Object, Object[])}).</p>
	 *
	 * <p>The return values of Lua calls initiated from this execution context will
	 * also be stored in a return buffer accessible by this method (e.g. by
	 * {@link ReturnBuffer#getAsArray()} or {@link ReturnBuffer#get(int)}).</p>
	 *
	 * <p><b>Note</b>: the return buffer instance may change between subsequent invokes
	 * and resumes of the same function. The reference to the {@code ReturnBuffer} instance
	 * should therefore not be retained by the executed function beyond the scope of a single
	 * invoke or resume.</p>
	 *
	 * @return  the return buffer used in this execution context
	 */
	@SuppressWarnings("unused")
	ReturnBuffer getReturnBuffer();

	/**
	 * Returns the current coroutine.
	 *
	 * @return  the current coroutine
	 */
	@SuppressWarnings("unused")
	Coroutine getCurrentCoroutine();

	/**
	 * Returns {@code true} if the current coroutine (as returned
	 * by {@link #getCurrentCoroutine()}) is the main coroutine.
	 *
	 * @return  {@code true} if the current coroutine is the main coroutine
	 */
	@SuppressWarnings("unused")
	boolean isInMainCoroutine();

	/**
	 * Returns the status of {@code coroutine} as seen from the perspective of this execution
	 * context.
	 *
	 * @param coroutine  the target coroutine, must not be {@code null}
	 * @return  the status of {@code coroutine} from the perspective of this execution context
	 *
	 * @throws NullPointerException  if {@code coroutine} is {@code null}
	 */
	Coroutine.Status getCoroutineStatus(Coroutine coroutine);

	/**
	 * Returns a new coroutine with the body {@code function}.
	 *
	 * <p>The coroutine will be initialised in the {@linkplain Coroutine.Status#SUSPENDED
	 * suspended state}. To resume the coroutine, use {@link #resume(Coroutine, Object[])}.</p>
	 *
	 * @param function  coroutine body, must not be {@code null}
	 * @return  a new (suspended) coroutine with the body {@code function}
	 *
	 * @throws NullPointerException  if {@code function} is {@code null}
	 */
	@SuppressWarnings("unused")
	Coroutine newCoroutine(LuaFunction function);

	/**
	 * Resumes the given coroutine {@code coroutine}, passing the arguments {@code args}
	 * to it.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * <p>The reference to the array {@code args} is not retained by the execution context;
	 * {@code args} may therefore be freely re-used by the caller.</p>
	 *
	 * @param coroutine  the coroutine to be resumed, must not be {@code null}
	 * @param args  arguments to be passed to {@code coroutine}, must not be {@code null}
	 *
	 * @throws UnresolvedControlThrowable  the control throwable for this coroutine switch
	 * @throws NullPointerException  if {@code coroutine} or {@code args} is {@code null}
	 * @throws IllegalCoroutineStateException  when {@code coroutine} cannot be resumed
	 */
	@SuppressWarnings("unused")
	void resume(Coroutine coroutine, @Nullable Object[] args) throws UnresolvedControlThrowable;

	/**
	 * Yields control to the coroutine resuming the current coroutine, passing the
	 * arguments {@code args} to it.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * <p>The reference to the array {@code args} is not retained by the execution context;
	 * {@code args} may therefore be freely re-used by the caller.</p>
	 *
	 * @param args  arguments to be passed to the resuming coroutine, must not be {@code null}
	 *
	 * @throws UnresolvedControlThrowable  the control throwable for this coroutine switch
	 * @throws NullPointerException  if {@code args} is {@code null}
	 * @throws IllegalCoroutineStateException  when yielding from a non-yieldable coroutine
	 */
	@SuppressWarnings("unused")
	void yield(@Nullable Object[] args) throws UnresolvedControlThrowable;

	/**
	 * Resumes the current call after the asynchronous task {@code task} has been completed.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * <p>In order to mark {@code task} as completed, the task must call
	 * {@link AsyncTask.ContinueCallback#finished()}.</p>
	 *
	 * @param task  the task to be executed, must not be {@code null}
	 *
	 * @throws UnresolvedControlThrowable  the control throwable for this control change
	 * @throws NullPointerException  if {@code task} is {@code null}
	 */
	@SuppressWarnings("unused")
	void resumeAfter(AsyncTask task) throws UnresolvedControlThrowable;

	/**
	 * Informs the scheduler that the current task is about to consume or has consumed
	 * {@code ticks} virtual ticks.
	 *
	 * <p>This method only registers {@code ticks} with the scheduler. In order to pause
	 * the execution if the scheduler indicates that it should be paused, use
	 * {@link #pauseIfRequested()}.</p>
	 *
	 * <p>The behaviour of this method is undefined if {@code ticks} is negative.</p>
	 *
	 * @param ticks  number of ticks to be registered with the scheduler, must not be negative
	 */
	@SuppressWarnings("unused")
	void registerTicks(int ticks);

	/**
	 * Informs the scheduler that a library function is about to consume or has consumed
	 * {@code ticks} virtual ticks in work that can't be paused, such as matching a pattern or
	 * building a long string in Java. Such work calls this every so often while it runs.
	 *
	 * <p>The scheduler may stop the work by throwing an unchecked exception from this method,
	 * such as a {@link net.sandius.rembulan.LuaRuntimeException}
	 * (see {@link SchedulingContext#registerTicksUnpausable(int)}).</p>
	 *
	 * <p>The default implementation calls {@link #registerTicks(int)}.</p>
	 *
	 * <p>The behaviour of this method is undefined if {@code ticks} is negative.</p>
	 *
	 * @param ticks  number of ticks to be registered with the scheduler, must not be negative
	 */
	default void registerTicksUnpausable(int ticks) {
		registerTicks(ticks);
	}

	/**
	 * Pauses the execution if the according to the scheduler this call should be paused.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * <p>To pause execution unconditionally, use {@link #pause()}.</p>
	 *
	 * @throws UnresolvedControlThrowable  the control throwable for this control change
	 */
	@SuppressWarnings("unused")
	void pauseIfRequested() throws UnresolvedControlThrowable;

	/**
	 * (Unconditionally) pauses the execution.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * @throws UnresolvedControlThrowable  the control throwable for this control change
	 */
	@SuppressWarnings("unused")
	void pause() throws UnresolvedControlThrowable;

	/**
	 * Moves the calls of the current coroutine from the Java stack to the heap, and goes on with
	 * them at once: the function that calls this goes on in its
	 * {@link Resumable#resume(ExecutionContext, Object)} method, where
	 * {@link CallFrame#callers(ExecutionContext)} gives all the calls that wait for it.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * <p>The default implementation does nothing: the calls stay where they are.</p>
	 *
	 * @throws UnresolvedControlThrowable  the control throwable for this control change
	 */
	default void unwind() throws UnresolvedControlThrowable {
		// no-op
	}

	/**
	 * Called by code compiled with debug hooks at the start of a line that has a breakpoint, or
	 * of every line while a debugger steps, followed by {@link #pauseIfRequested()}: see
	 * {@link SchedulingContext#lineHook(String, int, int)}.
	 *
	 * <p>The default implementation does nothing.</p>
	 *
	 * @param chunkName  the name of the chunk the line is in
	 * @param line  the line number
	 */
	@SuppressWarnings("unused")
	default void lineHook(String chunkName, int line) {
		// no-op
	}

	/**
	 * Called by code compiled with debug hooks right after a call has returned, while a debugger
	 * steps ({@link DebugHooks#stepping}), followed by {@link #pauseIfRequested()}: see
	 * {@link SchedulingContext#afterCallHook(String, int, int)}.
	 *
	 * <p>The default implementation does nothing.</p>
	 *
	 * @param chunkName  the name of the chunk the call is in
	 * @param line  the line of the call
	 */
	@SuppressWarnings("unused")
	default void afterCallHook(String chunkName, int line) {
		// no-op
	}

	/**
	 * Called by code compiled with debug hooks when a function starts (not when it resumes
	 * after a pause): see {@link SchedulingContext#lineHook(String, int, int)}, {@code depth}.
	 *
	 * <p>The default implementation does nothing.</p>
	 */
	default void callHook() {
		// no-op
	}

	/**
	 * Called by code compiled with debug hooks when a function ends: by a return, a tail call
	 * (the called function then starts) or an error; not when it pauses or yields.
	 *
	 * <p>The default implementation does nothing.</p>
	 */
	default void returnHook() {
		// no-op
	}

	/**
	 * Called by code compiled with debug hooks when an error is raised in it: see
	 * {@link SchedulingContext#errorHook(Throwable, boolean)}. If it returns {@code true},
	 * the code calls {@link #pause()} at once.
	 *
	 * <p>The default implementation returns {@code false}.</p>
	 *
	 * @param error  the error
	 * @return  {@code true} to stop at the error
	 */
	@SuppressWarnings("unused")
	default boolean errorHook(Throwable error) {
		return false;
	}

	/**
	 * Called by code compiled with debug hooks when it is resumed where it stopped at an
	 * error ({@link #errorHook(Throwable)}): the error to raise again, or {@code null} to run
	 * the statement again (after a hot reload).
	 *
	 * <p>The default implementation returns {@code null}.</p>
	 *
	 * @return  the error, or {@code null}
	 */
	default @Nullable Throwable errorResumed() {
		return null;
	}

	/**
	 * Called by a protected call ({@code pcall}, {@code xpcall}) before it calls the function
	 * whose errors it catches, while the call runs: errors in it are caught (see
	 * {@link SchedulingContext#errorHook(Throwable, boolean)}). Each call is followed by
	 * {@link #protectedCallEnds()}, also when the function pauses.
	 *
	 * <p>The default implementation does nothing.</p>
	 */
	default void protectedCallStarts() {
		// no-op
	}

	/**
	 * Called by a protected call after the function whose errors it catches has returned,
	 * raised an error or paused: see {@link #protectedCallStarts()}.
	 *
	 * <p>The default implementation does nothing.</p>
	 */
	default void protectedCallEnds() {
		// no-op
	}

}
