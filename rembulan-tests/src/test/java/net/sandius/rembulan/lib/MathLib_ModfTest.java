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
 * math.modf returns an integer argument as it is, and keeps a float integer part beyond
 * the integer range a float, as in Lua 5.3 (issue #131). The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class MathLib_ModfTest extends TestBase {

	@Test
	public void test_integers() throws Exception {
		String program = "local a, b = math.modf(9007199254740993)\n"
				+ "local c, d = math.modf(math.maxinteger)\n"
				+ "local e, f = math.modf(math.mininteger)\n"
				+ "return a, b, c, d, e, f";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 9007199254740993L, 0.0,
				Long.MAX_VALUE, 0.0, Long.MIN_VALUE, 0.0 });
	}

	@Test
	public void test_floats() throws Exception {
		String program = "local a, b = math.modf(3.5)\n"
				+ "local c, d = math.modf(-3.5)\n"
				+ "local e, f = math.modf(2^63)\n"
				+ "local g, h = math.modf(-2^63)\n"
				+ "local i, j = math.modf(-0.5)\n"
				+ "local k, l = math.modf(-0.0)\n"
				+ "return a, b, c, d, e, f, g, h, i, j, k, l";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 3L, 0.5, -3L, -0.5,
				0x1p63, 0.0, Long.MIN_VALUE, 0.0, 0L, -0.5, 0L, 0.0 });
	}

	@Test
	public void test_special_values() throws Exception {
		String program = "local a, b = math.modf(1e100)\n"
				+ "local c, d = math.modf(1/0)\n"
				+ "local e, f = math.modf(-1/0)\n"
				+ "local g, h = math.modf(0/0)\n"
				+ "return a, b, c, d, e, f, g ~= g, h ~= h";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 1e100, 0.0, Double.POSITIVE_INFINITY, 0.0,
				Double.NEGATIVE_INFINITY, 0.0, true, true });
	}

}
