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
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * {@code table.sort} with a comparison function compares as often when the function yields or
 * the call is paused as without (issue #120): it goes on where it was.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class TableLib_SortYieldTest extends TestBase {

	/** Lua: sorts n values, the comparison function yields every yieldEvery calls; the calls. */
	private static final String COMPARISONS = "local function comparisons(n, yieldEvery)\n"
			+ "  local t = {}\n"
			+ "  for i = 1, n do t[i] = (i * 37) % n end\n"
			+ "  local calls = 0\n"
			+ "  local sorter = coroutine.wrap(function()\n"
			+ "    table.sort(t, function(a, b)\n"
			+ "      calls = calls + 1\n"
			+ "      if calls % yieldEvery == 0 then coroutine.yield() end\n"
			+ "      return a < b\n"
			+ "    end)\n"
			+ "    return 'done'\n"
			+ "  end)\n"
			+ "  while sorter() ~= 'done' do end\n"
			+ "  for i = 2, n do assert(t[i - 1] <= t[i]) end\n"
			+ "  return calls\n"
			+ "end\n";

	@Test
	public void test_a_comparison_function_that_yields() throws Exception {
		Object[] actual = run(COMPARISONS
				+ "return comparisons(1000, 1000000000), comparisons(1000, 7), comparisons(1000, 1)");
		assertThat(actual[1]).isEqualTo(actual[0]);
		assertThat(actual[2]).isEqualTo(actual[0]);
	}

	@Test
	public void test_a_call_paused_after_every_tick() throws Exception {
		String program = "local t = {}\n"
				+ "for i = 1, 1000 do t[i] = (i * 37) % 1000 end\n"
				+ "local calls = 0\n"
				+ "table.sort(t, function(a, b) calls = calls + 1; return a < b end)\n"
				+ "for i = 2, #t do assert(t[i - 1] <= t[i]) end\n"
				+ "return calls";
		assertThat(sortPaused(program, 1)).isEqualTo(sortPaused(program, Long.MAX_VALUE));
	}

	/** Runs the program, resuming it after each pause of the tick limit; its first result. */
	private static Object sortPaused(String program, long tickLimit) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).installInto(state);
		LuaFunction main = CompilerChunkLoader.of(compilerSettings(), "SortYieldTest")
				.loadTextChunk(new Variable(env), "sort", program);
		DirectCallExecutor executor = DirectCallExecutor.newExecutorWithTickLimit(tickLimit);
		Continuation continuation = null;
		while (true) {
			try {
				Object[] result = continuation == null ? executor.call(state, main) : executor.resume(continuation);
				return result[0];
			}
			catch (CallPausedException ex) {
				continuation = ex.getContinuation();
			}
		}
	}

}
