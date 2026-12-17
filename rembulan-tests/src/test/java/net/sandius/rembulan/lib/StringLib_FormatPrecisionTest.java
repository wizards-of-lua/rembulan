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
 * {@code string.format} as Lua 5.3 for {@code %#o} with a precision (C's {@code #} raises the
 * precision only as far as needed to make the first digit a zero) and for a precision with a
 * leading zero (Lua allows at most two digits for the width and for the precision) (issue #151).
 * The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class StringLib_FormatPrecisionTest extends TestBase {

	private static final String ERROR = "invalid format (width or precision too long)";

	@Test
	public void test_alternate_octal_with_a_precision() throws Exception {
		Object[] actual = run("return string.format('[%#.3o] [%#.0o] [%#6.4o] [%#.1o]', 8, 0, 8, 0)");
		assertThat(actual).isEqualTo(new Object[] { "[010] [0] [  0010] [0]" });
	}

	@Test
	public void test_alternate_octal_without_a_precision() throws Exception {
		Object[] actual = run("return string.format('[%#o] [%#o] [%#.o] [%#5.o] [%#05o] [%#-6.2o] [%#.25o]',"
				+ " 0, 8, 0, 0, 8, 8, -1)");
		assertThat(actual).isEqualTo(new Object[] {
				"[0] [010] [0] [    0] [00010] [010   ] [0001777777777777777777777]" });
	}

	@Test
	public void test_at_most_two_digits_of_precision() throws Exception {
		Object[] actual = run("local t = {}\n"
				+ "for _, f in ipairs{'%.099f', '%5.012d', '%.000s', '%.0099f', '%.100d', '%100d'} do\n"
				+ "  local ok, e = pcall(string.format, f, 1)\n"
				+ "  t[#t + 1] = tostring(ok) .. ' ' .. e\n"
				+ "end\n"
				+ "return table.concat(t, '\\n')");
		assertThat(actual).isEqualTo(new Object[] { "false " + ERROR + "\n"
				+ "false " + ERROR + "\n"
				+ "false " + ERROR + "\n"
				+ "false " + ERROR + "\n"
				+ "false " + ERROR + "\n"
				+ "false " + ERROR });
	}

	@Test
	public void test_two_digits_with_leading_zeros_pass() throws Exception {
		Object[] actual = run("return string.format('[%.00s] [%.01d] [%5.d] [%0099d]', 'abc', 1, 1, 1)");
		assertThat(actual).isEqualTo(new Object[] { "[] [1] [    1] [" + zeros(98) + "1]" });
	}

	private static String zeros(int n) {
		StringBuilder result = new StringBuilder();
		for (int i = 0; i < n; i++) {
			result.append('0');
		}
		return result.toString();
	}

}
