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

package net.sandius.rembulan;

import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * The shifts by counts at the limits of the integers, as in Lua 5.3 (issue #127): a shift by 64 or
 * more positions in either direction gives 0, computed at run time and from constants. The expected
 * values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class LuaMathOperators_ShiftTest extends TestBase {

	private static final long MINI = Long.MIN_VALUE;

	@Test
	public void test_a_shift_by_mininteger_gives_zero() throws Exception {
		String program = "local mini, maxi = math.mininteger, math.maxinteger\n"
				+ "local fmini = tonumber('-0x1p63')\n"
				+ "return 1 << mini, 1 >> mini, -1 << mini, -1 >> mini, maxi << mini, 1 << fmini, 5 >> fmini";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 0L, 0L, 0L, 0L, 0L, 0L, 0L });
	}

	@Test
	public void test_negative_counts_shift_the_other_way() throws Exception {
		String program = "local mini = math.mininteger\n"
				+ "return -1 << -63, -1 >> -63, -1 << -64, -1 >> -64, -1 << (mini + 1), -1 >> (mini + 1), 3 << -1, 3 >> -1";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 1L, MINI, 0L, 0L, 0L, 0L, 1L, 6L });
	}

	@Test
	public void test_constant_shifts_by_mininteger() throws Exception {
		String program = "return 1 << 0x8000000000000000, -1 >> 0x8000000000000000, 1 << -2^63, 5 >> -2^63";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 0L, 0L, 0L, 0L });
	}

}
