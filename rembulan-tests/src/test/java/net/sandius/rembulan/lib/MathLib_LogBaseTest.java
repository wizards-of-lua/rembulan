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
 * math.log with base 10 and base 2 is exact for the powers of the base, as in Lua 5.3 (issue #129).
 * The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class MathLib_LogBaseTest extends TestBase {

	@Test
	public void test_base_10() throws Exception {
		String program = "local bad = 0\n"
				+ "for e = -307, 308 do\n"
				+ "  if 10.0^e == tonumber('1e' .. e) and math.log(10.0^e, 10) ~= e then bad = bad + 1 end\n"
				+ "end\n"
				+ "return math.floor(math.log(1000, 10)), math.floor(math.log(1e15, 10)), math.log(1e-300, 10), bad";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 3L, 15L, -300.0, 0L });
	}

	@Test
	public void test_base_2() throws Exception {
		String program = "local bad = 0\n"
				+ "for e = -1074, 1023 do\n"
				+ "  if math.log(2.0^e, 2) ~= e then bad = bad + 1 end\n"
				+ "end\n"
				+ "return math.log(8, 2), math.log(2^-1074, 2), math.log(2^-1022, 2), math.log(2^1023, 2), bad";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 3.0, -1074.0, -1022.0, 1023.0, 0L });
	}

	@Test
	public void test_special_values() throws Exception {
		String program = "local nan = math.log(-1, 2)\n"
				+ "return math.log(0, 2), math.log(0, 10), nan ~= nan, math.log(1/0, 2), math.log(1/0, 10)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] {
				Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, true,
				Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY });
	}

}
