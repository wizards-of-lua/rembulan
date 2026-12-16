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
 * {@code debug.traceback} and {@code debug.getinfo} show the calls of a coroutine that died of
 * an error, as in Lua 5.3 (issue #109). The expected values are PUC-Lua 5.3.6's but for the
 * names of locals, which Rembulan doesn't know ({@code in local 'inner'} in PUC-Lua).
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class DebugLib_DeadCoroutineTest {

	private static Object[] run(String program) throws Exception {
		return DebugLib_GetInfoTest.run("dead.lua", program);
	}

	private static final String INNER = "local co = coroutine.create(function()\n"
			+ "  local function inner() error('x') end\n"
			+ "  inner()\n"
			+ "end)\n"
			+ "local ok, e = coroutine.resume(co)\n";

	@Test
	public void test_traceback() throws Exception {
		String program = INNER + "return e, debug.traceback(co)";
		assertThat(run(program)).isEqualTo(new Object[] { "dead.lua:2: x", "stack traceback:\n"
				+ "\t[C]: in function 'error'\n"
				+ "\tdead.lua:2: in function <dead.lua:2>\n"
				+ "\tdead.lua:3: in function <dead.lua:1>" });
	}

	@Test
	public void test_getinfo() throws Exception {
		String program = INNER + "local t = {}\n"
				+ "for l = 0, 2 do\n"
				+ "  local i = debug.getinfo(co, l, 'Sl')\n"
				+ "  t[#t + 1] = i.short_src .. ':' .. i.currentline .. ' ' .. i.what\n"
				+ "    .. ' ' .. i.linedefined\n"
				+ "end\n"
				+ "return table.concat(t, ', '), debug.getinfo(co, 3)";
		assertThat(run(program)).isEqualTo(new Object[] {
				"[C]:-1 C -1, dead.lua:2 Lua 2, dead.lua:3 Lua 1", null });
	}

	@Test
	public void test_after_a_yield() throws Exception {
		String program = "local co = coroutine.create(function()\n"
				+ "  local function f() coroutine.yield() local x = nil + 1 end\n"
				+ "  f()\n"
				+ "end)\n"
				+ "coroutine.resume(co)\n"
				+ "local ok, e = coroutine.resume(co)\n"
				+ "return e, debug.traceback(co, 'msg'), debug.traceback(co, nil, 1)";
		assertThat(run(program)).isEqualTo(new Object[] {
				"dead.lua:2: attempt to perform arithmetic on a nil value",
				"msg\n"
						+ "stack traceback:\n"
						+ "\tdead.lua:2: in function <dead.lua:2>\n"
						+ "\tdead.lua:3: in function <dead.lua:1>",
				"stack traceback:\n"
						+ "\tdead.lua:3: in function <dead.lua:1>" });
	}

	@Test
	public void test_a_function_written_in_java() throws Exception {
		String program = "local co = coroutine.create(error)\n"
				+ "coroutine.resume(co, 'x')\n"
				+ "return debug.traceback(co)";
		assertThat(run(program)).isEqualTo(new Object[] { "stack traceback:\n"
				+ "\t[C]: in function 'error'" });
	}

	@Test
	public void test_ended_without_an_error_no_calls() throws Exception {
		String program = "local co = coroutine.create(function() return 1 end)\n"
				+ "coroutine.resume(co)\n"
				+ "return debug.traceback(co), debug.getinfo(co, 0)";
		assertThat(run(program)).isEqualTo(new Object[] { "stack traceback:", null });
	}

}
