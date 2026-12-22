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

package net.sandius.rembulan.compiler;

import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.Variable;
import net.sandius.rembulan.env.RuntimeEnvironments;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.lib.StandardLibrary;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * A function expression gives the closure it gave last time if that closure has the same
 * upvalues, as PUC-Lua 5.3 caches the last closure of each prototype (issue #158). The
 * expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class Closure_EqualityTest extends TestBase {

	private static Object[] runWithDebug(String program) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).withDebug(true).installInto(state);
		LuaFunction main = CompilerChunkLoader.of(compilerSettings(), "Closure_EqualityTest")
				.loadTextChunk(new Variable(env), "closures", program);
		return call(state, main);
	}

	@Test
	public void test_a_closure_over_the_same_local_is_reused() throws Exception {
		String program = "local v = 0\n"
				+ "local fs = {}\n"
				+ "for i = 1, 2 do fs[i] = function() return v end end\n"
				+ "local obj, gs = {}, {}\n"
				+ "for i = 1, 2 do function obj.f() return v end; gs[i] = obj.f end\n"
				+ "local t, n = {}, 0\n"
				+ "for i = 1, 3 do t[function() return v end] = true end\n"
				+ "for _ in pairs(t) do n = n + 1 end\n"
				+ "return fs[1] == fs[2], gs[1] == gs[2], n";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { true, true, 1L });
	}

	@Test
	public void test_a_closure_is_reused_in_a_debug_compile_too() throws Exception {
		// a debug compile keeps the visible locals (here the loop's i) as hidden upvalues for
		// hot reload (issue #173); they don't count
		String program = "local v = 0\n"
				+ "local fs = {}\n"
				+ "for i = 1, 2 do fs[i] = function() return v end end\n"
				+ "local gs = {}\n"
				+ "for i = 1, 2 do local w = i; gs[i] = function() return 1 end end\n"
				+ "local hs = {}\n"
				+ "for i = 1, 2 do hs[i] = function() return i end end\n"
				+ "return fs[1] == fs[2], gs[1] == gs[2], hs[1] == hs[2]";
		Object[] actual = run(compilerSettings().withDebugHooks(true), program);
		assertThat(actual).isEqualTo(new Object[] { true, true, false });
	}

	@Test
	public void test_a_closure_over_a_new_local_is_new() throws Exception {
		String program = "local fs = {}\n"
				+ "for i = 1, 2 do local w = i; fs[i] = function() return w end end\n"
				+ "local gs = {}\n"
				+ "for i = 1, 2 do gs[i] = function() return i end end\n"
				+ "return fs[1] == fs[2], gs[1] == gs[2]";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { false, false });
	}

	@Test
	public void test_an_enclosing_upvalue_reuses_only_the_last_closure() throws Exception {
		String program = "local function mk(y) return function() return function() return y end end end\n"
				+ "local a, b = mk(1), mk(2)\n"
				+ "local a1 = a(); local a2 = a(); local b1 = b(); local a3 = a()\n"
				+ "return a1 == a2, a1 == a3, a1 == b1, a3()";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { true, false, false, 1L });
	}

	@Test
	public void test_a_function_without_upvalues_is_reused() throws Exception {
		String program = "local function mk() return function() return 1 end end\n"
				+ "return mk() == mk()";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { true });
	}

	@Test
	public void test_two_function_expressions_give_two_closures() throws Exception {
		String program = "local x = 1\n"
				+ "local p = function() return x end\n"
				+ "local q = function() return x end\n"
				+ "local function mk(y)\n"
				+ "  return function()\n"
				+ "    local z = y\n"
				+ "    return function() return y, z end\n"
				+ "  end\n"
				+ "end\n"
				+ "local m = mk(1)\n"
				+ "return p == q, m() == m()";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { false, false });
	}

	@Test
	public void test_the_upvalues_are_compared_as_they_are_now() throws Exception {
		String program = "local s1, s2 = 1, 2\n"
				+ "local function mk() return function() return s1 end end\n"
				+ "local function other() return s2 end\n"
				+ "local c1 = mk()\n"
				+ "debug.upvaluejoin(c1, 1, other, 1)\n"
				+ "local c2 = mk()\n"
				+ "return c1 == c2, c1(), c2()";
		Object[] actual = runWithDebug(program);
		assertThat(actual).isEqualTo(new Object[] { false, 2L, 1L });
	}

}
