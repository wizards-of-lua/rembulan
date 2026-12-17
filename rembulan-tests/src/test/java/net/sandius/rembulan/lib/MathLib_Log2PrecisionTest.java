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
 * math.log(x, 2) keeps its precision for x just below a power of two (issue #146). The expected
 * values are PUC-Lua 5.3.6's (C's log2); a result may differ from them in the last digit only.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class MathLib_Log2PrecisionTest extends TestBase {

	private static final String CHECK = "local function off(x, expected)\n"
			+ "  local r = math.log(x, 2)\n"
			+ "  return math.abs(r - expected) > math.abs(expected) * 2^-52\n"
			+ "end\n";

	@Test
	public void test_just_below_one() throws Exception {
		String program = CHECK
				+ "return off(1 - 2^-53, -1.6017132519074588e-16), off(0.9999999999, -1.442695160330221e-10),\n"
				+ "  off(0.99, -0.014499569695115089), off(0.75, -0.41503749927884381), off(0.7, -0.51457317282975834)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { false, false, false, false, false });
	}

	@Test
	public void test_just_below_other_powers_of_two() throws Exception {
		String program = CHECK
				+ "return off(2 - 2^-52, 1 - 1.6017132519074588e-16), off((1 - 2^-53) * 2^-10, -10 - 1.6017132519074588e-16),\n"
				+ "  off(1.5, 0.58496250072115619), off(3, 1.5849625007211561), off(1e-5, -16.609640474436812)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { false, false, false, false, false });
	}

}
