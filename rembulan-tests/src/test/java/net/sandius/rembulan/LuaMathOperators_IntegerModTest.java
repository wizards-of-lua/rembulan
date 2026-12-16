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
 * The integer modulo for operands at the limits of the integers, as in Lua 5.3 (issue #91),
 * computed at run time and from constants. The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class LuaMathOperators_IntegerModTest extends TestBase {

	private static final long MAXI = Long.MAX_VALUE;

	private static final long MINI = Long.MIN_VALUE;

	@Test
	public void test_operands_at_the_limits() throws Exception {
		String program = "local mini, maxi = math.mininteger, math.maxinteger\n"
				+ "return mini % -1, maxi % -1, (mini + 1) % mini, mini % maxi,\n"
				+ "  (maxi - 1) % maxi, mini % -2, maxi % -2";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 0L, 0L, MINI + 1, MAXI - 1, MAXI - 1, 0L, -1L });
	}

	@Test
	public void test_constant_operands_at_the_limits() throws Exception {
		String program = "return 9223372036854775807 % -1, 9223372036854775806 % 9223372036854775807";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 0L, MAXI - 1 });
	}

	@Test
	public void test_the_sign_of_the_result_is_the_sign_of_the_divisor() throws Exception {
		String program = "local mini, maxi = math.mininteger, math.maxinteger\n"
				+ "return 7 % -3, -7 % 3, -7 % -3, 6 % -3, mini % mini, maxi % maxi";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { -2L, 2L, -1L, 0L, 0L, 0L });
	}

}
