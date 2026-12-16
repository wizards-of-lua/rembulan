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
 * 1 ^ x is 1 for every x, also for inf and nan, and (-1) ^ (+-inf) is 1, as in Lua 5.3
 * (issue #128). The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class LuaMathOperators_PowTest extends TestBase {

	@Test
	public void test_at_runtime() throws Exception {
		String program = "local one, mone, inf, nan = tonumber('1'), tonumber('-1'), 1/0, 0/0\n"
				+ "local x = mone ^ 0.5\n"
				+ "return one ^ inf, one ^ -inf, one ^ nan, 1.0 ^ nan, mone ^ inf, mone ^ -inf,\n"
				+ "  nan ^ 0, x ~= x, (-2) ^ inf";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, true,
				Double.POSITIVE_INFINITY });
	}

	@Test
	public void test_constants() throws Exception {
		String program = "return 1 ^ (1/0), 1 ^ (0/0), (-1) ^ (1/0), (-1) ^ (-1/0), 1 ^ (-1/0)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 1.0, 1.0, 1.0, 1.0, 1.0 });
	}

}
