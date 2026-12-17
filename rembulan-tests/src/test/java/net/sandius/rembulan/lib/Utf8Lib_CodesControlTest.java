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
 * The iterator of {@code utf8.codes} takes a control value that is not an integer (nil, a
 * float with a fraction, a string that isn't a numeral, no value) as 0 and starts over, and
 * {@code utf8.codepoint} refuses a slice of more than 10^6 bytes with the message of Lua 5.3
 * (issue #161). The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class Utf8Lib_CodesControlTest extends TestBase {

	@Test
	public void test_a_control_value_that_is_not_an_integer_starts_over() throws Exception {
		Object[] actual = run("local f, s = utf8.codes('ab')\n"
				+ "local function n(c) return table.concat({f(s, c)}, ',') end\n"
				+ "return n(nil), n(1.5), n('x'), n(true), n('1'), n(2.0), n(' 0x1 '), n(0), n(-5), n(1)");
		assertThat(actual).isEqualTo(new Object[] {
				"1,97", "1,97", "1,97", "1,97", "2,98", "", "2,98", "1,97", "1,97", "2,98" });
	}

	@Test
	public void test_no_control_value_starts_over() throws Exception {
		Object[] actual = run("local f = utf8.codes('ab') return f('ab')");
		assertThat(actual).isEqualTo(new Object[] { 1L, 97L });
	}

	@Test
	public void test_a_slice_too_long_for_codepoint() throws Exception {
		Object[] actual = run("local function m(f) local ok, e = pcall(f); return (e:gsub('^[^:]*:%d+: ', '')) end\n"
				+ "local s = string.rep('a', 1000001)\n"
				+ "return m(function() return utf8.codepoint(s, 1, -1) end), select('#', utf8.codepoint(s, 2, 1001))");
		assertThat(actual).isEqualTo(new Object[] { "stack overflow (string slice too long)", 1000L });
	}

}
