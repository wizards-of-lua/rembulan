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
import net.sandius.rembulan.load.ChunkLoader;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * A function is defined on the line of its parameter list, or of the keyword {@code function} in
 * a function statement, as in Lua 5.3 (issue #124): {@code debug.getinfo}'s {@code linedefined}
 * and the "function at line" of the compiler's limits. The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class DebugLib_LineDefinedTest extends TestBase {

	/** Runs the program with a standard library that has the debug library and {@code load}. */
	private static Object[] runWithDebug(String program) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		ChunkLoader loader = CompilerChunkLoader.of(compilerSettings(), "LineDefinedTest");
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).withLoader(loader).withDebug(true)
				.installInto(state);
		LuaFunction main = loader.loadTextChunk(new Variable(env), "test", program);
		return call(state, main);
	}

	@Test
	public void test_linedefined() throws Exception {
		String program = "local f = function\n"
				+ "(a) return a end\n"
				+ "local function g\n"
				+ "(a) return a end\n"
				+ "function h\n"
				+ "(a) return a end\n"
				+ "local function k(a) return a end\n"
				+ "return debug.getinfo(f).linedefined, debug.getinfo(g).linedefined,\n"
				+ "  debug.getinfo(h).linedefined, debug.getinfo(k).linedefined";
		assertThat(runWithDebug(program)).isEqualTo(new Object[] { 2L, 4L, 5L, 7L });
	}

	@Test
	public void test_limit_names_the_function_line() throws Exception {
		String program = "local nest = string.rep('(', 300) .. '1' .. string.rep(')', 300)\n"
				+ "local _, a = load('function h\\n()\\n  local x = ' .. nest .. '\\nend', '=a')\n"
				+ "local _, b = load('local f = function\\n()\\n  local x = ' .. nest .. '\\nend', '=b')\n"
				+ "return a, b";
		Object[] result = runWithDebug(program);
		assertThat(new String[] { String.valueOf(result[0]), String.valueOf(result[1]) }).containsExactly(
				"a:3: too many C levels (limit is 200) in function at line 1 near '('",
				"b:3: too many C levels (limit is 200) in function at line 2 near '('");
	}

}
