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

package net.sandius.rembulan.lib;

import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.Variable;
import net.sandius.rembulan.compiler.CompilerChunkLoader;
import net.sandius.rembulan.env.RuntimeEnvironments;
import net.sandius.rembulan.exec.CallPausedException;
import net.sandius.rembulan.exec.Continuation;
import net.sandius.rembulan.exec.DirectCallExecutor;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.testenv.TestBase;
import org.junit.Test;

/**
 * Endless recursion raises "stack overflow" also when its calls wait on the heap: after a
 * {@code coroutine.yield}, or a pause of the call by the host, only the innermost frame is back
 * on the Java stack, so the Java stack doesn't fill up (issue #121).
 */
public class StackOverflow_PausedTest extends TestBase {

	/** A depth far beyond the limit: a recursion this deep has no limit. */
	private static final int NO_LIMIT_DEPTH = 500_000;

	@Test(timeout = 60000)
	public void test_endless_recursion_that_yields_raises_stack_overflow() throws Exception {
		String program = String.join("\n",
				"local depth = 0",
				"local function f()",
				"  depth = depth + 1",
				"  if depth % 1000 == 0 then coroutine.yield() end",
				"  return 1 + f()",
				"end",
				"local co = coroutine.wrap(function() return pcall(f) end)",
				"local ok, msg",
				"repeat ok, msg = co() until ok ~= nil or depth > " + NO_LIMIT_DEPTH,
				"return ok, msg, depth");

		Object[] actual = run(program);

		assertThat(actual[0]).isEqualTo(false);
		assertThat(String.valueOf(actual[1])).contains("stack overflow");
		assertThat(((Number) actual[2]).longValue()).isLessThan(NO_LIMIT_DEPTH);
	}

	@Test(timeout = 60000)
	public void test_endless_recursion_that_the_host_pauses_raises_stack_overflow() throws Exception {
		String program = String.join("\n",
				"local depth = 0",
				"local function f()",
				"  depth = depth + 1",
				"  if depth > " + NO_LIMIT_DEPTH + " then error('no limit', 0) end",
				"  return 1 + f()",
				"end",
				"local ok, msg = pcall(f)",
				"return ok, msg, depth");

		Object[] actual = runPaused(program, 1000);

		assertThat(actual[0]).isEqualTo(false);
		assertThat(String.valueOf(actual[1])).contains("stack overflow");
		assertThat(((Number) actual[2]).longValue()).isLessThan(NO_LIMIT_DEPTH);
	}

	/** Runs the program, resuming it after each pause of the tick limit; its results. */
	private static Object[] runPaused(String program, long tickLimit) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).installInto(state);
		LuaFunction main = CompilerChunkLoader.of(compilerSettings(), "StackOverflowPausedTest")
				.loadTextChunk(new Variable(env), "paused", program);
		DirectCallExecutor executor = DirectCallExecutor.newExecutorWithTickLimit(tickLimit);
		Continuation continuation = null;
		while (true) {
			try {
				return continuation == null ? executor.call(state, main) : executor.resume(continuation);
			}
			catch (CallPausedException ex) {
				continuation = ex.getContinuation();
			}
		}
	}

}
