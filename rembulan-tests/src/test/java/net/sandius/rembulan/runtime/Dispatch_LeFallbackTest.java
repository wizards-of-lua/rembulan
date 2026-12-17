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

package net.sandius.rembulan.runtime;

import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * {@code a <= b} without {@code __le} evaluates {@code not (b < a)} with the {@code __lt} of b
 * first, as in Lua 5.3 (issue #164). The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class Dispatch_LeFallbackTest extends TestBase {

	@Test
	public void test_le_uses_lt_of_the_second_operand_first() throws Exception {
		String program = "local log = {}\n"
				+ "local A = setmetatable({}, {__lt = function() log[#log + 1] = 'A' return true end})\n"
				+ "local B = setmetatable({}, {__lt = function() log[#log + 1] = 'B' return true end})\n"
				+ "local r1, r2 = A <= B, A >= B\n"
				+ "return r1, r2, table.concat(log, ' ')";
		assertThat(run(program)).isEqualTo(new Object[] { false, false, "B A" });
	}

}
