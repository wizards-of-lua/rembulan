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

import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * table.move decides whether the destination is the source table with {@code ==}, {@code __eq}
 * included, and only when the ranges overlap; it checks its first argument before the fifth, as
 * in Lua 5.3 (issue #160). The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class TableLib_MoveSameTableTest extends TestBase {

	// two proxies of one store, equal by __eq; log records __eq and the reads and writes
	private static final String PROXIES = "local store, log = {1, 2, 3}, {}\n"
			+ "local yields = false\n"
			+ "local mt = {__eq = function(a, b) log[#log + 1] = 'eq'; if yields then coroutine.yield() end; return true end,\n"
			+ "  __index = function(_, k) log[#log + 1] = 'r' .. k; return store[k] end,\n"
			+ "  __newindex = function(_, k, v) log[#log + 1] = 'w' .. k; store[k] = v end}\n"
			+ "local a, b = setmetatable({}, mt), setmetatable({}, mt)\n"
			+ "local function state() local s = table.concat(store, ' ') .. ' / ' .. table.concat(log, ' '); log = {}; return s end\n";

	// the error message of a call, without the position
	private static final String MESSAGE = "local function m(f) local ok, e = pcall(f); return (e:gsub('^[^:]*:%d+: ', '')) end\n";

	@Test
	public void test_tables_equal_by_eq_are_the_same_table() throws Exception {
		Object[] actual = run(PROXIES + "table.move(a, 1, 3, 2, b) local s1 = state()\n"
				+ "store = {1, 2, 3} table.move(a, 2, 3, 1, b) local s2 = state()\n"
				+ "store = {1, 2, 3} table.move(a, 1, 2, 3, b) local s3 = state()\n"
				+ "store = {1, 2, 3} table.move(a, 1, 2, 2, a) local s4 = state()\n"
				+ "return s1, s2, s3, s4");
		assertThat(actual).isEqualTo(new Object[] {
				"1 1 2 3 / eq r3 w4 r2 w3 r1 w2", "2 3 3 / r2 w1 r3 w2", "1 2 1 2 / r1 w3 r2 w4", "1 1 2 / r2 w3 r1 w2" });
	}

	@Test
	public void test_tables_not_equal_by_eq_are_other_tables() throws Exception {
		Object[] actual = run("local mt = {__eq = function() return false end}\n"
				+ "local a = setmetatable({1, 2, 3}, mt)\n"
				+ "local b = setmetatable({}, {__index = a, __newindex = a, __eq = mt.__eq})\n"
				+ "table.move(a, 1, 3, 2, b) return table.concat(a, ' ')");
		assertThat(actual).isEqualTo(new Object[] { "1 1 1 1" });
	}

	@Test
	public void test_eq_can_yield() throws Exception {
		// not in PUC-Lua, where a metamethod called by a library function can't yield
		Object[] actual = run(PROXIES + "yields = true\n"
				+ "local co = coroutine.wrap(function() table.move(a, 1, 3, 2, b) return 'done' end)\n"
				+ "local first = co() return first, co(), state()");
		assertThat(actual).isEqualTo(new Object[] { null, "done", "1 1 2 3 / eq r3 w4 r2 w3 r1 w2" });
	}

	@Test
	public void test_the_order_of_the_checks() throws Exception {
		Object[] actual = run(MESSAGE + "return m(function() return table.move(nil, 1, 2, 3, 5) end),\n"
				+ "  m(function() return table.move(5, 1, 2, 3, nil) end), m(function() return table.move({}, 1, 2, 3, 5) end),\n"
				+ "  m(function() return table.move(nil, 'x', 2, 3, 5) end), m(function() return table.move(nil, 1, 2, 3, {}) end),\n"
				+ "  m(function() return table.move(nil, 1, math.maxinteger, 2, 5) end)");
		assertThat(actual).isEqualTo(new Object[] {
				"bad argument #1 to 'move' (table expected, got nil)",
				"bad argument #1 to 'move' (table expected, got number)",
				"bad argument #5 to 'move' (table expected, got number)",
				"bad argument #2 to 'move' (number expected, got string)",
				"bad argument #1 to 'move' (table expected, got nil)",
				"bad argument #1 to 'move' (table expected, got nil)" });
	}

}
