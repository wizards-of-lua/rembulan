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
 * A numeric for loop with a step of zero, a NaN limit, a float limit in an integer loop or an
 * integer limit in a float loop runs as in PUC-Lua 5.3.6 (issue #139): it counts up only if the
 * step is greater than zero; an integer loop rounds a float limit to an integer and clips a limit
 * beyond the range of integers (NaN counts as below it), and starts at zero if that limit lies on
 * the side it counts away from (then it doesn't run, or with a step of zero runs with zero); a
 * float loop converts the limit to a float. The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class NumericFor_LimitAndStepTest extends TestBase {

	// the first three values of a loop with their types, then "..." if it goes on,
	// e.g. "integer:3 integer:3 integer:3 ..."
	private static final String LOOP = "local function loop(a, b, c)\n"
			+ "  local r = {}\n"
			+ "  for i = a, b, c do\n"
			+ "    if #r == 3 then r[4] = '...'; break end\n"
			+ "    r[#r + 1] = math.type(i) .. ':' .. tostring(i)\n"
			+ "  end\n"
			+ "  return table.concat(r, ' ')\n"
			+ "end\n";

	@Test
	public void test_step_zero() throws Exception {
		String program = LOOP
				+ "local t = {}\n"
				+ "for i = 3, 1, 0 do t[#t + 1] = i; if #t == 3 then break end end\n"
				+ "return #t, loop(1, 3, 0), loop(3, 1, 0), loop(1, 1, 0), loop(5, 3, 0.0), loop(5, 3, -0.0),\n"
				+ "  loop(1.0, 3, 0), loop(2, 2.5, 0), loop(3, 2.5, 0), loop(1, 2^63, 0), loop(1, -2^63, 0)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] {
				3L, "", "integer:3 integer:3 integer:3 ...", "integer:1 integer:1 integer:1 ...",
				"float:5.0 float:5.0 float:5.0 ...", "float:5.0 float:5.0 float:5.0 ...",
				"", "integer:2 integer:2 integer:2 ...", "integer:3 integer:3 integer:3 ...",
				"", "integer:1 integer:1 integer:1 ..." });
	}

	@Test
	public void test_step_zero_and_a_limit_below_the_integers() throws Exception {
		String program = LOOP
				+ "local t, u = {}, {}\n"
				+ "for i = 5, -1e100, 0 do t[#t + 1] = i; if #t == 3 then break end end\n"
				+ "for i = 5, 0/0, 0 do u[#u + 1] = i; if #u == 3 then break end end\n"
				+ "return table.concat(t, ' '), table.concat(u, ' '), loop(5, -1e100, 0), loop(5, 0/0, 0),\n"
				+ "  loop(5, 1e100, 0), loop(math.maxinteger, 1e100, 0), loop(5, -1e100, 1), loop(5, 1e100, -1)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] {
				"0 0 0", "0 0 0", "integer:0 integer:0 integer:0 ...", "integer:0 integer:0 integer:0 ...",
				"", "integer:9223372036854775807 integer:9223372036854775807 integer:9223372036854775807 ...",
				"", "" });
	}

	@Test
	public void test_nan() throws Exception {
		String program = LOOP
				+ "local nan = 0/0\n"
				+ "return loop(5, nan, 1), loop(5, nan, -1), loop(5.0, nan, -1), loop(5, nan, -1.0),\n"
				+ "  loop(1, 3, nan), loop(nan, 3, 1), loop(nan, 3, 0)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] {
				"", "integer:5 integer:4 integer:3 ...", "", "", "", "", "" });
	}

	@Test
	public void test_integer_limit_of_a_float_loop() throws Exception {
		String program = LOOP
				+ "return loop(2^53 + 4, (1 << 53) + 3, 4), loop(math.maxinteger + 0.0, math.maxinteger, 2^62),\n"
				+ "  loop(-2^53 - 4, -(1 << 53) - 3, -4.0)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] {
				"float:9.007199254741e+15", "float:9.2233720368548e+18", "float:-9.007199254741e+15" });
	}

	@Test
	public void test_float_limit_of_an_integer_loop() throws Exception {
		String program = LOOP
				+ "return loop(1, 2.5, 1), loop(3, 1.5, -1), loop(math.maxinteger, 1e100, -1),\n"
				+ "  loop(math.mininteger, -1e100, 1), loop(math.maxinteger - 1, 1e100, 1),\n"
				+ "  loop(math.mininteger + 1, -1e100, -1), loop(math.maxinteger, 2^63, 1)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] {
				"integer:1 integer:2", "integer:3 integer:2", "", "",
				"integer:9223372036854775806 integer:9223372036854775807 integer:-9223372036854775808 ...",
				"integer:-9223372036854775807 integer:-9223372036854775808 integer:9223372036854775807 ...",
				"integer:9223372036854775807 integer:-9223372036854775808 integer:-9223372036854775807 ..." });
	}

}
