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
 * {@code table.remove}'s message for a position out of bounds names argument #1, as in Lua 5.3
 * (issue #168), where {@code table.insert}'s names argument #2. The expected values are
 * PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class TableLib_RemovePositionTest extends TestBase {

	@Test
	public void test_remove_names_argument_1() throws Exception {
		String program = "local t = setmetatable({}, {__len = function() return -1 end})\n"
				+ "local _, a = pcall(table.remove, {1, 2, 3}, 7)\n"
				+ "local _, b = pcall(table.remove, {42}, 0)\n"
				+ "local _, c = pcall(table.remove, t, 1)\n"
				+ "return a, b, c";
		Object[] actual = run(program);
		assertThat(new String[] { String.valueOf(actual[0]), String.valueOf(actual[1]), String.valueOf(actual[2]) })
				.containsOnly("bad argument #1 to 'remove' (position out of bounds)");
	}

	@Test
	public void test_insert_names_argument_2() throws Exception {
		Object[] actual = run("local _, a = pcall(table.insert, {1, 2, 3}, 7, 1) return a");
		assertThat(String.valueOf(actual[0])).isEqualTo("bad argument #2 to 'insert' (position out of bounds)");
	}

	@Test
	public void test_a_position_in_bounds_is_removed() throws Exception {
		assertThat(run("local t = setmetatable({}, {__len = function() return -1 end})\n"
				+ "return table.remove(t, -1), table.remove({1, 2, 3}, 4), table.remove({1, 2, 3}, 2)"))
				.containsExactly(null, null, 2L);
	}

}
