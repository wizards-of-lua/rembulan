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
 * table.concat with a range at the limits of the integers, as in Lua 5.3 (issue #89), for a plain
 * table and for one with {@code __index}. The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class TableLib_ConcatRangeTest extends TestBase {

	@Test
	public void test_a_range_that_ends_at_maxinteger() throws Exception {
		String program = "local maxi = math.maxinteger\n"
				+ "return table.concat({[maxi] = 'alo'}, 'x', maxi, maxi),\n"
				+ "  table.concat({[maxi] = 'alo', [maxi - 1] = 'y'}, '-', maxi - 1, maxi)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "alo", "y-alo" });
	}

	@Test
	public void test_a_range_that_ends_at_maxinteger_with_index() throws Exception {
		String program = "local maxi = math.maxinteger\n"
				+ "local p = setmetatable({}, {__index = function(t, k) return 'v' .. (k - maxi + 2) end})\n"
				+ "return table.concat(p, ',', maxi - 2, maxi), table.concat(p, ',', maxi, maxi)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "v0,v1,v2", "v2" });
	}

	@Test
	public void test_ranges_at_mininteger_and_empty_ranges() throws Exception {
		String program = "local maxi, mini = math.maxinteger, math.mininteger\n"
				+ "return table.concat({[mini] = 'alo', [mini + 1] = 'y'}, '-', mini, mini + 1),\n"
				+ "  table.concat({}, 'x', maxi, maxi - 1), table.concat({}, 'x', maxi, mini)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "alo-y", "", "" });
	}

}
