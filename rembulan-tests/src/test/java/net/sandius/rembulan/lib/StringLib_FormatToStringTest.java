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
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * {@code string.format}'s {@code %s} calls {@code __tostring} of every value that has one,
 * strings and numbers included, as Lua 5.3's {@code luaL_tolstring} does (issue #150). The
 * expected values are PUC-Lua 5.3.6's, apart from the yield, which Lua doesn't allow there.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class StringLib_FormatToStringTest extends TestBase {

	/** Runs the program as {@link #run(String, Object...)} does, with the debug library. */
	private static Object[] runWithDebug(String program) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).withDebug(true).installInto(state);
		LuaFunction main = CompilerChunkLoader.of(compilerSettings(), "FormatToStringTest")
				.loadTextChunk(new Variable(env), "test", program);
		return call(state, main);
	}

	@Test
	public void test_tostring_of_strings() throws Exception {
		Object[] actual = run("getmetatable('').__tostring = function(s) return '<' .. #s .. '>' end\n"
				+ "return string.format('%s|%3s|%-4s|%.1s', 'abc', 'd', 'ef', 'ghi')");
		assertThat(actual).isEqualTo(new Object[] { "<3>|<1>|<2> |<" });
	}

	@Test
	public void test_tostring_of_numbers() throws Exception {
		Object[] actual = runWithDebug("debug.setmetatable(0, {\n"
				+ "  __tostring = function(n) return math.type(n) end})\n"
				+ "return string.format('%s %s %5s', 7, 1.5, 2)");
		assertThat(actual).isEqualTo(new Object[] { "integer float integer" });
	}

	@Test
	public void test_the_result_of_tostring_is_checked() throws Exception {
		Object[] actual = run("local mt = getmetatable('')\n"
				+ "mt.__tostring = function(s) return 42 end\n"
				+ "local a = string.format('%s', 'abc')\n"
				+ "mt.__tostring = function(s) return {} end\n"
				+ "local ok, e = pcall(string.format, '%s', 'abc')\n"
				+ "return a, ok, e");
		assertThat(actual).isEqualTo(new Object[] { "42", false, "'__tostring' must return a string" });
	}

	@Test
	public void test_without_tostring() throws Exception {
		Object[] actual = run("return string.format('%s %s %s %5.1s', 7, 1.5, 'abc', 'xyz')");
		assertThat(actual).isEqualTo(new Object[] { "7 1.5 abc     x" });
	}

	@Test
	public void test_a_yield_in_tostring_of_a_string() throws Exception {
		Object[] actual = run("getmetatable('').__tostring = function(s) coroutine.yield(s) return s:upper() end\n"
				+ "local co = coroutine.wrap(function() return string.format('[%s|%4s]', 'ab', 'cd') end)\n"
				+ "return co(), co(), co()");
		assertThat(actual).isEqualTo(new Object[] { "ab", "cd", "[AB|  CD]" });
	}

}
