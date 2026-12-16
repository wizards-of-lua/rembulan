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
 * The results of math.ceil, math.floor, math.fmod, math.ult and math.random, as in Lua 5.3
 * (issue #92). The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class MathLib_ResultsTest extends TestBase {

	private static final double TWO_POW_63 = Math.pow(2, 63);

	@Test
	public void test_ceil_returns_an_integer() throws Exception {
		String program = "return math.ceil(3.4), math.type(math.ceil(3.4)), math.ceil(-3.4),\n"
				+ "  math.ceil(-2^63), math.type(math.ceil(-2^63))";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 4L, "integer", -3L, Long.MIN_VALUE, "integer" });
	}

	@Test
	public void test_floor_and_ceil_keep_a_float_out_of_the_integer_range() throws Exception {
		String program = "return math.floor(2^63), math.ceil(2^63), math.floor(-2^63),\n"
				+ "  math.type(math.floor(-2^63)), math.floor(1/0), math.ceil(-1/0)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { TWO_POW_63, TWO_POW_63, Long.MIN_VALUE, "integer",
				Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY });
	}

	@Test
	public void test_fmod_truncates_the_quotient() throws Exception {
		String program = "return math.fmod(-6.0, 4), math.fmod(6, -4.0), math.fmod(5.5, 2),\n"
				+ "  math.fmod(-6, 4), math.fmod(math.mininteger, -1), math.fmod(1, 1/0)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { -2.0, 2.0, 1.5, -2L, 0L, 1.0 });
	}

	@Test
	public void test_random_accepts_the_largest_intervals() throws Exception {
		String program = "local maxi, mini = math.maxinteger, math.mininteger\n"
				+ "local a, b, c = math.random(0, maxi), math.random(mini, -1), math.random(mini + 1, 0)\n"
				+ "return math.type(a), a >= 0, math.type(b), b < 0, math.type(c), c <= 0,\n"
				+ "  math.random(maxi, maxi), math.random(mini, mini)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "integer", true, "integer", true, "integer", true,
				Long.MAX_VALUE, Long.MIN_VALUE });
	}

	@Test
	public void test_random_errors() throws Exception {
		String program = "local function err(...)\n"
				+ "  local ok, msg = pcall(math.random, ...)\n"
				+ "  return not ok and msg\n"
				+ "end\n"
				+ "return err(math.mininteger, 0):find('(interval too large)', 1, true) ~= nil,\n"
				+ "  err(3, 2):find('(interval is empty)', 1, true) ~= nil,\n"
				+ "  err(1, 2, 3), err('x', 2, 3)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { true, true, "wrong number of arguments",
				"wrong number of arguments" });
	}

	@Test
	public void test_ult_compares_as_unsigned_integers() throws Exception {
		String program = "return math.ult(2, -1), math.ult(-1, 2), math.ult(-2, -1), math.ult(1, 2),\n"
				+ "  math.ult(2, 2)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { true, false, true, true, false });
	}

}
