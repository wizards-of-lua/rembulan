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
 * table.concat, insert, move, remove and sort accept a value that is not a table if its metatable
 * has the fields they need ({@code __index} to read, {@code __newindex} to write, {@code __len}
 * for the length), and go through its metamethods, as in Lua 5.3 (issue #149). The expected
 * values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class TableLib_NonTableArgumentsTest extends TestBase {

	// numbers stand for the table store; log records the reads and writes
	private static final String PROXY = "local store, log = {5, 3, 4, 1, 2}, {}\n"
			+ "debug.setmetatable(0, {__index = function(o, k) log[#log + 1] = 'r' .. k; return store[k] end,\n"
			+ "  __newindex = function(o, k, v) log[#log + 1] = 'w' .. k; store[k] = v end,\n"
			+ "  __len = function() return #store end})\n"
			+ "local function state() return table.concat(store, ',') .. ' / ' .. table.concat(log, ' ') end\n";

	// the error message of a call, without the position
	private static final String MESSAGE = "local function m(f) local ok, e = pcall(f); return (e:gsub('^[^:]*:%d+: ', '')) end\n";

	/** Runs the program with the debug library (for debug.setmetatable). */
	private static Object[] runWithDebug(String program) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).withDebug(true).installInto(state);
		LuaFunction main = CompilerChunkLoader.of(compilerSettings(), "NonTableArgumentsTest")
				.loadTextChunk(new Variable(env), "test", program);
		return call(state, main);
	}

	@Test
	public void test_concat() throws Exception {
		Object[] actual = runWithDebug(PROXY + "return table.concat(7, ','), state()");
		assertThat(actual).isEqualTo(new Object[] { "5,3,4,1,2", "5,3,4,1,2 / r1 r2 r3 r4 r5" });
	}

	@Test
	public void test_insert() throws Exception {
		Object[] actual = runWithDebug(PROXY + "table.insert(7, 2, 9) table.insert(7, 8) return state()");
		assertThat(actual).isEqualTo(new Object[] { "5,9,3,4,1,2,8 / r5 w6 r4 w5 r3 w4 r2 w3 w2 w7" });
	}

	@Test
	public void test_move() throws Exception {
		Object[] actual = runWithDebug(PROXY
				+ "local t = table.move(7, 2, 4, 1, {}) return #t, t[1], t[3], table.move(7, 1, 3, 2) == 7, state()");
		assertThat(actual).isEqualTo(new Object[] { 3L, 3L, 1L, true, "5,5,3,4,2 / r2 r3 r4 r3 w4 r2 w3 r1 w2" });
	}

	@Test
	public void test_move_into_a_value() throws Exception {
		Object[] actual = runWithDebug(PROXY + "local s = {10, 20, 30} return table.move(s, 1, 3, 2, 7) == 7, state()");
		assertThat(actual).isEqualTo(new Object[] { true, "5,10,20,30,2 / w2 w3 w4" });
	}

	@Test
	public void test_remove() throws Exception {
		Object[] actual = runWithDebug(PROXY + "return table.remove(7, 2), table.remove(7), state()");
		assertThat(actual).isEqualTo(new Object[] { 3L, 2L, "5,4,1 / r2 r3 w2 r4 w3 r5 w4 w5 r4 w4" });
	}

	@Test
	public void test_sort() throws Exception {
		Object[] actual = runWithDebug(PROXY + "table.sort(7) local s = table.concat(store, ',')\n"
				+ "table.sort(7, function(a, b) return a > b end) return s, table.concat(store, ',')");
		assertThat(actual).isEqualTo(new Object[] { "1,2,3,4,5", "5,4,3,2,1" });
	}

	@Test
	public void test_a_string_can_be_read() throws Exception {
		assertThat(runWithDebug("return #table.move('abc', 1, 2, 1, {})")).isEqualTo(new Object[] { 0L });
	}

	@Test
	public void test_a_value_without_the_fields_is_refused() throws Exception {
		Object[] actual = runWithDebug(MESSAGE
				+ "return m(function() return table.insert('abc', 'x') end), m(function() return table.remove('abc') end),\n"
				+ "  m(function() return table.concat('abc') end), m(function() return table.sort('abc') end),\n"
				+ "  m(function() return table.move('abc', 1, 2, 3) end), m(function() return table.move({1}, 1, 2, 3, 'abc') end)");
		assertThat(actual).isEqualTo(new Object[] {
				"bad argument #1 to 'insert' (table expected, got string)",
				"bad argument #1 to 'remove' (table expected, got string)",
				"bad argument #1 to 'concat' (table expected, got string)",
				"bad argument #1 to 'sort' (table expected, got string)",
				"bad argument #1 to 'move' (table expected, got string)",
				"bad argument #5 to 'move' (table expected, got string)" });
	}

	@Test
	public void test_the_message_names_the_type_by_its_name_field() throws Exception {
		Object[] actual = runWithDebug(MESSAGE
				+ "debug.setmetatable(true, {__name = 'Bool', __index = function(o, k) return k end})\n"
				+ "return m(function() return table.concat(true) end), table.concat(table.move(true, 1, 3, 1, {}), ',')");
		assertThat(actual).isEqualTo(new Object[] { "bad argument #1 to 'concat' (table expected, got Bool)", "1,2,3" });
	}

	@Test
	public void test_nil_and_no_value_with_a_metatable() throws Exception {
		Object[] actual = runWithDebug("debug.setmetatable(nil, {__index = function(o, k) return k * 2 end, __len = function() return 3 end})\n"
				+ "return table.concat(nil, ','), table.concat()");
		assertThat(actual).isEqualTo(new Object[] { "2,4,6", "246" });
	}

}
