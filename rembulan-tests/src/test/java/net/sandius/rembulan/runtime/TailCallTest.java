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

import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.Variable;
import net.sandius.rembulan.compiler.CompilerChunkLoader;
import net.sandius.rembulan.env.RuntimeEnvironments;
import net.sandius.rembulan.exec.DirectCallExecutor;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.lib.StandardLibrary;
import net.sandius.rembulan.testenv.TestBase;
import org.junit.Test;

/**
 * As in Lua 5.3, only the call of a Lua function in {@code return f(...)} is a tail call: any
 * other value is called while the function waits, so that errors get the position of the
 * {@code return} (issue #113). The expected values are PUC-Lua 5.3.6's.
 */
public class TailCallTest extends TestBase {

	/** Runs the program with the debug library. */
	private static Object[] runWithDebug(String program) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).withDebug(true).installInto(state);
		LuaFunction main = CompilerChunkLoader.of("TailCallTest")
				.loadTextChunk(new Variable(env), "LuaProgramChunk", program);
		return DirectCallExecutor.newExecutor().call(state, main);
	}

	@Test
	public void test_error_positions() throws Exception {
		String program = "local function f() return string.rep() end\n"
				+ "local function g() return error('x') end\n"
				+ "local function h() return undefinedfn() end\n"
				+ "local co = coroutine.wrap(function() error('y', 0) end)\n"
				+ "local function k()\n"
				+ "  return co()\n"
				+ "end\n"
				+ "local function e(f) local ok, m = pcall(f) return m end\n"
				+ "return e(f), e(g), e(h), e(function()\n"
				+ "  k()\n"
				+ "end)";
		assertThat(run(program)).containsExactly(
				"LuaProgramChunk:1: bad argument #1 to 'rep' (string expected, got no value)",
				"LuaProgramChunk:2: x",
				"LuaProgramChunk:3: attempt to call a nil value",
				"LuaProgramChunk:6: y");
	}

	@Test
	public void test_results() throws Exception {
		String program = "local function count(...) return select('#', ...) end\n"
				+ "local function va(...) return count(...) end\n"
				+ "local function vj(...) return select('#', ...) end\n"
				+ "local function multi() return 1, 2, 3 end\n"
				+ "local function mx() return math.max(multi()) end\n"
				+ "local function fmt(...) return string.format(...) end\n"
				+ "return va(1, nil, 3), vj(1, nil, 3, nil), mx(), fmt('%d-%s', 1, 'a'),\n"
				+ "  (function() return pcall(error, 'e') end)()";
		assertThat(run(program)).containsExactly(3L, 4L, 3L, "1-a", false, "e");
	}

	@Test
	public void test_yield_of_a_library_function() throws Exception {
		String program = "local w = coroutine.wrap(function(a)\n"
				+ "  local b = coroutine.yield(a + 1)\n"
				+ "  return coroutine.yield(b * 2)\n"
				+ "end)\n"
				+ "return w(1), w(5), w('done')";
		assertThat(run(program)).containsExactly(2L, 10L, "done");
	}

	@Test
	public void test_lua_functions_still_make_tail_calls() throws Exception {
		String program = "local function loop(n) if n == 0 then return 'loop' end return loop(n - 1) end\n"
				+ "local t = setmetatable({}, {__call = function(self, n)\n"
				+ "  if n == 0 then return 'call' end\n"
				+ "  return self(n - 1)\n"
				+ "end})\n"
				+ "return loop(1000000), t(1000000)";
		assertThat(run(program)).containsExactly("loop", "call");
	}

	@Test
	public void test_traceback_and_getinfo() throws Exception {
		String program = "local function tb() return debug.traceback('m') end\n"
				+ "local function gi() return debug.getinfo(1, 'Sl') end\n"
				+ "local i = gi()\n"
				+ "return tb(), i.what, i.currentline";
		Object[] result = runWithDebug(program);
		assertThat(result).hasSize(3);
		assertThat((String) result[0]).startsWith("m\nstack traceback:\n\tLuaProgramChunk:1: in ")
				.doesNotContain("(...tail calls...)");
		assertThat(result[1]).isEqualTo("Lua");
		assertThat(result[2]).isEqualTo(2L);
	}

}
