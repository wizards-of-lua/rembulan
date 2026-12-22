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

/**
 * An interface to the cooperative scheduler used in executing Lua programs.
 *
 * <p>The interface specifies two methods: {@link #registerTicks(int)} and {@link #shouldPause()}.
 * The former is used by an {@link ExecutionContext} to register ticks spent in executing
 * a Lua program; the latter is used by ExecutionContexts to determine whether the execution
 * should be paused. Library functions doing long work in Java register its ticks with
 * {@link #registerTicksUnpausable(int)}.</p>
 *
 * <p>For basic implementations of this interface, see the utility class
 * {@link net.sandius.rembulan.impl.SchedulingContexts}.</p>
 */
public interface SchedulingContext {

	/**
	 * Informs the scheduler that the current task is about to consume or has consumed
	 * {@code ticks} virtual ticks.
	 *
	 * <p>This method only registers {@code ticks} with the scheduler, irrespective
	 * of whether the current task should be paused. In order to check whether execution
	 * should be paused, use {@link #shouldPause()}.</p>
	 *
	 * <p>The behaviour of this method is undefined if {@code ticks} is negative.</p>
	 *
	 * <p><b>Note</b>: this method is not meant to be used directly by Lua programs, but rather
	 * to be called by the implementations of {@link ExecutionContext#registerTicks(int)}.</p>
	 *
	 * @param ticks  number of ticks to be registered with the scheduler, must not be negative
	 */
	void registerTicks(int ticks);

	/**
	 * Informs the scheduler that a library function is about to consume or has consumed
	 * {@code ticks} virtual ticks in work that can't be paused, such as matching a pattern or
	 * building a long string in Java.
	 *
	 * <p>Such work registers its ticks every so often while it runs. Before its first
	 * registration, a call registers 0 ticks with {@link #registerTicks(int)}: so the ticks
	 * registered here since the last {@code registerTicks} are those of one call. Unlike after
	 * {@link #registerTicks(int)}, the execution can't be paused here: a scheduler that wants
	 * to stop the work may throw an unchecked exception instead, such as a
	 * {@link net.sandius.rembulan.LuaRuntimeException}, which aborts the library function with
	 * a Lua error.</p>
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
	 * Polls the scheduler, returning {@code true} if the current task should be paused.
	 *
	 * <p><b>Note</b>: this method is not meant to be used directly by Lua programs, but rather
	 * to be called by the implementations of {@link ExecutionContext#pauseIfRequested()}.</p>
	 *
	 * @return  {@code true} if the current task should be paused
	 */
	boolean shouldPause();

	/**
	 * Called at the start of every line of code compiled with debug hooks
	 * ({@code CompilerSettings.debugHooks()}), before {@link #shouldPause()} is asked: a debugger
	 * stops at a breakpoint or after a step by returning {@code true} from the next
	 * {@link #shouldPause()}.
	 *
	 * <p>Only lines with a breakpoint call it ({@link DebugHooks#setBreakpoint(String, int,
	 * boolean)}), or every line while {@link DebugHooks#stepping} is set. A debugger that steps
	 * over or out of a call compares {@code depth} with the depth it stopped at.</p>
	 *
	 * <p>The default implementation does nothing.</p>
	 *
	 * @param chunkName  the name of the chunk the line is in
	 * @param line  the line number
	 * @param depth  the number of functions compiled with debug hooks that run, including this
	 *               one, in the running coroutine and the coroutines that resumed it: 1 in the
	 *               main chunk, 2 in a function it called, ...
	 */
	default void lineHook(String chunkName, int line, int depth) {
		// no-op
	}

	/**
	 * Called by code compiled with debug hooks right after a call has returned, inside the
	 * statement that made it, while {@link DebugHooks#stepping} is set, before
	 * {@link #shouldPause()} is asked: a debugger that steps out of a function stops there,
	 * in the middle of its caller's statement, by returning {@code true} from the next
	 * {@link #shouldPause()}. The call's results wait while the code is paused there.
	 *
	 * <p>{@code depth} is that of the function that made the call, as in
	 * {@link #lineHook(String, int, int)}: a debugger that stopped in the called function, at
	 * a greater depth, has come back out of it.</p>
	 *
	 * <p>The default implementation does nothing.</p>
	 *
	 * @param chunkName  the name of the chunk the call is in
	 * @param line  the line of the call
	 * @param depth  the depth of the function that made the call
	 */
	default void afterCallHook(String chunkName, int line, int depth) {
		// no-op
	}

	/**
	 * Called by code compiled with debug hooks when an error is raised in it, once per error
	 * (not again in each function it passes): a debugger stops there by returning {@code true}.
	 * The function then pauses at the start of the statement that raised the error, with the
	 * values its local variables had at the error. When it is resumed there, the error goes on
	 * as if it had not stopped; after a hot reload or a jump ({@link HotReload}), the function
	 * goes on from its new place instead, and the error is dropped.
	 *
	 * <p>Unlike {@link #shouldPause()}, the answer pauses at once: the function can't go on
	 * after the error.</p>
	 *
	 * <p>The default implementation returns {@code false}.</p>
	 *
	 * @param error  the error
	 * @param caught  {@code true} if a protected call ({@code pcall}, {@code xpcall},
	 *                {@code coroutine.resume}) catches it, else it ends the call
	 * @return  {@code true} to stop at the error
	 */
	default boolean errorHook(Throwable error, boolean caught) {
		return false;
	}

}
