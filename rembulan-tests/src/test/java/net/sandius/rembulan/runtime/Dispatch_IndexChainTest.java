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
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.lib.StandardLibrary;
import net.sandius.rembulan.load.ChunkLoader;
import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * {@code __index} and {@code __newindex} chains as in Lua 5.3 (issue #148): a value that is
 * neither a table nor a function is indexed in turn, through its own metatable, and a chain may
 * follow 2000 metamethods. The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class Dispatch_IndexChainTest extends TestBase {

	@Test
	public void test_index_through_a_string() throws Exception {
		String program = "return setmetatable({}, {__index = 'abc'}).len == string.len";
		assertThat(run(program)).isEqualTo(new Object[] { true });
	}

	@Test
	public void test_index_through_a_file() throws Exception {
		String program = "return setmetatable({}, {__index = io.stdout}).write == io.stdout.write";
		assertThat(run(program)).isEqualTo(new Object[] { true });
	}

	@Test
	public void test_errors_name_the_value_without_a_metatable() throws Exception {
		String program = "local function msg(f) return select(2, pcall(f)) end\n"
				+ "return msg(function() return setmetatable({}, {__index = false}).x end),\n"
				+ "  msg(function() return setmetatable({}, {__index = 7}).x end),\n"
				+ "  msg(function() setmetatable({}, {__newindex = false}).x = 1 end),\n"
				+ "  msg(function() setmetatable({}, {__newindex = 's'}).x = 1 end)";
		Object[] actual = run(program);
		assertThat(actual).hasSize(4);
		assertThat(String.valueOf(actual[0])).endsWith("attempt to index a boolean value");
		assertThat(String.valueOf(actual[1])).endsWith("attempt to index a number value");
		assertThat(String.valueOf(actual[2])).endsWith("attempt to index a boolean value");
		assertThat(String.valueOf(actual[3])).endsWith("attempt to index a string value");
	}

	@Test
	public void test_through_a_value_with_a_metatable() throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).withDebug(true).installInto(state);
		ChunkLoader loader = CompilerChunkLoader.of(compilerSettings(), "Dispatch_IndexChainTest");
		String program = "local log = {}\n"
				+ "local p = setmetatable({}, {__newindex = function(t, k, v) log[#log + 1] = k .. '=' .. v end})\n"
				+ "debug.setmetatable(true, {__newindex = p, __index = function(b, k) return k .. '!' end})\n"
				+ "local t = setmetatable({}, {__newindex = true, __index = true})\n"
				+ "t.y = 5\n"
				+ "local z = t.z\n"
				+ "debug.setmetatable(true, nil)\n"
				+ "return table.concat(log, ','), z, rawget(t, 'y'), rawget(p, 'y')";
		LuaFunction main = loader.loadTextChunk(new Variable(env), "test", program);
		assertThat(call(state, main)).isEqualTo(new Object[] { "y=5", "z!", null, null });
	}

	@Test
	public void test_index_chain_of_2000_metamethods() throws Exception {
		String program = "local function chain(n, field)\n"
				+ "  local t = {x = 1}\n"
				+ "  for i = 1, n do t = setmetatable({}, {[field] = t}) end\n"
				+ "  return t\n"
				+ "end\n"
				+ "local a, b = chain(2000, '__index'), chain(2001, '__index')\n"
				+ "local c, d = chain(2000, '__newindex'), chain(2001, '__newindex')\n"
				+ "return a.x, (pcall(function() return b.x end)), pcall(function() c.x = 2 end),\n"
				+ "  (pcall(function() d.x = 2 end))";
		assertThat(run(program)).isEqualTo(new Object[] { 1L, false, true, false });
	}

}
