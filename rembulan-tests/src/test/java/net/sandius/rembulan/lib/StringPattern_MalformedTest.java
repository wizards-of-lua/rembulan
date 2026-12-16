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
 * Malformed patterns raise an error, as in Lua 5.3: {@code %f} without a set and {@code %0}
 * (issue #90). The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class StringPattern_MalformedTest extends TestBase {

	private static final String FAILS = "local function fails(msg, f, ...)\n"
			+ "  local ok, err = pcall(f, ...)\n"
			+ "  return not ok and string.find(err, msg, 1, true) ~= nil\n"
			+ "end\n";

	@Test
	public void test_f_without_a_set() throws Exception {
		String program = FAILS + "local m = \"missing '[' after '%f' in pattern\"\n"
				+ "return fails(m, string.find, 'f', '%f'), fails(m, string.find, 'fa', '%fa'),\n"
				+ "  fails(m, string.match, 'af', 'a%f')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { true, true, true });
	}

	@Test
	public void test_percent_zero() throws Exception {
		String program = FAILS + "local m = 'invalid capture index %0'\n"
				+ "return fails(m, string.find, '0', '%0'), fails(m, string.find, 'a', '(%0)'),\n"
				+ "  fails(m, string.gsub, 'a0', '%0', 'x')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { true, true, true });
	}

	@Test
	public void test_frontiers_back_references_and_sets_still_work() throws Exception {
		String program = "local s = 'f0 aa0 word'\n"
				+ "local a, b = string.find(s, '%f[a]')\n"
				+ "local c, d = string.find(s, '(a)%1')\n"
				+ "local e = string.find(s, '[%f]')\n"
				+ "local f = string.find(s, '[%0]')\n"
				+ "return a, b, c, d, e, f, string.gsub('abc', '%w', '%0%0')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 4L, 3L, 4L, 5L, 1L, 2L, "aabbcc", 3L });
	}

}
