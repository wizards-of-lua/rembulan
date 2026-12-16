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
 * The float modulo for an infinite divisor and for large quotients, as in Lua 5.3 (issue #104),
 * computed at run time and from constants. The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class LuaMathOperators_FloatModTest extends TestBase {

	private static final double INF = Double.POSITIVE_INFINITY;

	@Test
	public void test_an_infinite_divisor() throws Exception {
		String program = "local huge = math.huge\n"
				+ "return 1 % huge, -1 % huge, 1e30 % -huge, -1 % -huge, 1 % (1/0)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 1.0, INF, -INF, -1.0, 1.0 });
	}

	@Test
	public void test_large_quotients() throws Exception {
		String program = "local a, b = 1e308, 3\n"
				+ "return a % b, 1e308 % 3, 1e17 % 7.0";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 2.0, 2.0, 5.0 });
	}

	@Test
	public void test_signs_zeros_and_nan() throws Exception {
		String program = "local huge = math.huge\n"
				+ "local z, n1, n2 = -0.0 % 1, huge % 1, 0.0 % 0\n"
				+ "return 5.5 % -2, -5.5 % 2, 5.25 % 0.5, -6.0 % 4, 1 / z, 1 / (0.0 % -1),\n"
				+ "  n1 ~= n1, n2 ~= n2";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { -0.5, 0.5, 0.25, 2.0, -INF, INF, true, true });
	}

}
