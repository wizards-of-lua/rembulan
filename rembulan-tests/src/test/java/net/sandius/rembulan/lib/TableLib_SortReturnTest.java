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
 * {@code table.sort} returns no values (issue #141), also when it sorts numbers or strings
 * directly and when there is nothing to sort.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class TableLib_SortReturnTest extends TestBase {

	@Test
	public void test_a_sort_of_numbers_or_strings_returns_nothing() throws Exception {
		Object[] actual = run("return select('#', table.sort({3, 1, 2})), select('#', table.sort({'b', 'a'}))");
		assertThat(actual).isEqualTo(new Object[] { 0L, 0L });
	}

	@Test
	public void test_a_sort_of_less_than_two_values_returns_nothing() throws Exception {
		Object[] actual = run("local one = setmetatable({}, {__len = function() return 1 end})\n"
				+ "return select('#', table.sort({})), select('#', table.sort({5})), select('#', table.sort(one))");
		assertThat(actual).isEqualTo(new Object[] { 0L, 0L, 0L });
	}

	@Test
	public void test_a_sort_with_a_comparison_function_returns_nothing() throws Exception {
		Object[] actual = run("return select('#', table.sort({3, 1, 2}, function(a, b) return a > b end))");
		assertThat(actual).isEqualTo(new Object[] { 0L });
	}

	@Test
	public void test_a_tail_call_of_sort_returns_nothing() throws Exception {
		Object[] actual = run("local function sorted(t) return table.sort(t) end\n"
				+ "return select('#', sorted({2, 1})), select('#', sorted({})), select('#', sorted({'y', 'x'}))");
		assertThat(actual).isEqualTo(new Object[] { 0L, 0L, 0L });
	}

}
