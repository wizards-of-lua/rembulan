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

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code debug.traceback} (issue #97) gives a traceback as PUC-Lua 5.3.6 does: also after a
 * pause, and in a message handler of {@code xpcall} with the calls that raised the error. The
 * expected tracebacks are PUC-Lua's but for the names of locals and upvalues, which Rembulan
 * doesn't know ({@code in local 'f'} in PUC-Lua), and the last line, the C function that runs
 * the main chunk in PUC-Lua.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class DebugLib_TracebackTest {

	private static Object[] run(String program) throws Exception {
		return DebugLib_GetInfoTest.run("traceback.lua", program);
	}

	@Test
	public void test_traceback() throws Exception {
		String program = "local function f()\n"
				+ "  return (debug.traceback('here'))\n"
				+ "end\n"
				+ "local function g()\n"
				+ "  local t = f()\n"
				+ "  return t\n"
				+ "end\n"
				+ "local t = g()\n"
				+ "return t";
		assertThat(run(program)).isEqualTo(new Object[] { "here\n"
				+ "stack traceback:\n"
				+ "\ttraceback.lua:2: in function <traceback.lua:1>\n"
				+ "\ttraceback.lua:5: in function <traceback.lua:4>\n"
				+ "\ttraceback.lua:8: in main chunk" });
	}

	@Test
	public void test_after_a_pause() throws Exception {
		String program = "local function f()\n"
				+ "  pause()\n"
				+ "  return (debug.traceback(nil, 1))\n"
				+ "end\n"
				+ "local t = f()\n"
				+ "return t";
		assertThat(run(program)).isEqualTo(new Object[] { "stack traceback:\n"
				+ "\ttraceback.lua:3: in function <traceback.lua:1>\n"
				+ "\ttraceback.lua:5: in main chunk" });
	}

	@Test
	public void test_global_names() throws Exception {
		String program = "function show() return (debug.traceback('', 0)) end\n"
				+ "local _, t = pcall(show)\n"
				+ "return t";
		assertThat(run(program)).isEqualTo(new Object[] { "\n"
				+ "stack traceback:\n"
				+ "\t[C]: in function 'debug.traceback'\n"
				+ "\ttraceback.lua:1: in function 'show'\n"
				+ "\t[C]: in function 'pcall'\n"
				+ "\ttraceback.lua:2: in main chunk" });
	}

	@Test
	public void test_message_handler() throws Exception {
		String program = "local function f()\n"
				+ "  error('x')\n"
				+ "end\n"
				+ "local _, t = xpcall(f, debug.traceback)\n"
				+ "return t";
		assertThat(run(program)).isEqualTo(new Object[] { "traceback.lua:2: x\n"
				+ "stack traceback:\n"
				+ "\t[C]: in function 'error'\n"
				+ "\ttraceback.lua:2: in function <traceback.lua:1>\n"
				+ "\t[C]: in function 'xpcall'\n"
				+ "\ttraceback.lua:4: in main chunk" });
	}

	@Test
	public void test_message_handler_with_a_level() throws Exception {
		String program = "local function f()\n"
				+ "  local t = nil\n"
				+ "  return t.x\n"
				+ "end\n"
				+ "local _, t = xpcall(f, function(e) return debug.traceback(e, 2) end)\n"
				+ "return t";
		assertThat(run(program)).isEqualTo(new Object[] { "traceback.lua:3: attempt to index a nil value\n"
				+ "stack traceback:\n"
				+ "\ttraceback.lua:3: in function <traceback.lua:1>\n"
				+ "\t[C]: in function 'xpcall'\n"
				+ "\ttraceback.lua:5: in main chunk" });
	}

	@Test
	public void test_message_handler_after_a_pause() throws Exception {
		String program = "local function g()\n"
				+ "  pause()\n"
				+ "  error('x')\n"
				+ "end\n"
				+ "local function f()\n"
				+ "  g()\n"
				+ "end\n"
				+ "local _, t = xpcall(f, debug.traceback)\n"
				+ "return t";
		assertThat(run(program)).isEqualTo(new Object[] { "traceback.lua:3: x\n"
				+ "stack traceback:\n"
				+ "\t[C]: in function 'error'\n"
				+ "\ttraceback.lua:3: in function <traceback.lua:1>\n"
				+ "\ttraceback.lua:6: in function <traceback.lua:5>\n"
				+ "\t[C]: in function 'xpcall'\n"
				+ "\ttraceback.lua:8: in main chunk" });
	}

	@Test
	public void test_suspended_coroutine() throws Exception {
		String program = "local co = coroutine.create(function()\n"
				+ "  local function inner() coroutine.yield() end\n"
				+ "  inner()\n"
				+ "end)\n"
				+ "coroutine.resume(co)\n"
				+ "return debug.traceback(co, 'co')";
		assertThat(run(program)).isEqualTo(new Object[] { "co\n"
				+ "stack traceback:\n"
				+ "\t[C]: in function 'coroutine.yield'\n"
				+ "\ttraceback.lua:2: in function <traceback.lua:2>\n"
				+ "\ttraceback.lua:3: in function <traceback.lua:1>" });
	}

	@Test
	public void test_handler_of_an_error_raised_again_by_a_wrapped_coroutine() throws Exception {
		// the calls of the handler's coroutine, not those of the wrapped one
		String program = "local co = coroutine.wrap(function()\n"
				+ "  local function inner() coroutine.yield() error('x') end\n"
				+ "  inner()\n"
				+ "end)\n"
				+ "co()\n"
				+ "local _, t = xpcall(function()\n"
				+ "  co()\n"
				+ "end, debug.traceback)\n"
				+ "return t";
		assertThat(run(program)).isEqualTo(new Object[] { "traceback.lua:7: traceback.lua:2: x\n"
				+ "stack traceback:\n"
				+ "\t[C]: in ?\n"
				+ "\ttraceback.lua:7: in function <traceback.lua:6>\n"
				+ "\t[C]: in function 'xpcall'\n"
				+ "\ttraceback.lua:6: in main chunk" });
	}

	@Test
	public void test_levels_left_out() throws Exception {
		String program = "local function rec(n)\n"
				+ "  if n == 0 then return (debug.traceback()) end\n"
				+ "  local t = rec(n - 1)\n"
				+ "  return t\n"
				+ "end\n"
				+ "local t = rec(30)\n"
				+ "local _, lines = t:gsub('\\n', '')\n"
				+ "return lines, t:match('\\n\\t%.%.%.\\n') ~= nil, t:match('[^\\t]*$')";
		// 10 levels, "...", 11 levels
		assertThat(run(program)).isEqualTo(new Object[] { 22L, true, "traceback.lua:6: in main chunk" });
	}

	@Test
	public void test_message() throws Exception {
		String program = "local t = {}\n"
				+ "return debug.traceback(t) == t, (debug.traceback(12, 50))";
		assertThat(run(program)).isEqualTo(new Object[] { true, "12\nstack traceback:" });
	}

}
