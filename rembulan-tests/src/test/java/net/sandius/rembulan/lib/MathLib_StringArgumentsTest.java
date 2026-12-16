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
 * A string argument of math.abs and math.fmod is a float, as in Lua 5.3 (issue #105); the
 * other functions give the same results as before. The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class MathLib_StringArgumentsTest extends TestBase {

	@Test
	public void test_abs_and_fmod_of_strings_are_floats() throws Exception {
		String program = "return math.abs('-3'), math.fmod('7', '3'), math.fmod(7, '3'), math.abs('0x10')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 3.0, 1.0, 1.0, 16.0 });
	}

	@Test
	public void test_integers_stay_integers() throws Exception {
		String program = "return math.abs(-3), math.fmod(7, 3), math.floor('3'), math.ceil('3.5'),\n"
				+ "  math.tointeger('3'), math.type(math.floor('3'))";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 3L, 1L, 3L, 4L, 3L, "integer" });
	}

}
