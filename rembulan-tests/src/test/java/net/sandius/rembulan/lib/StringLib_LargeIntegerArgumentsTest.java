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
 * Positions and counts beyond 32 bits in string.byte, string.find, string.match, string.gsub,
 * string.rep and select, as in Lua 5.3 (issue #133): positions beyond the string are clipped to it,
 * a count beyond the number of matches or values means all of them. The expected values are
 * PUC-Lua 5.3.6's, except where noted.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class StringLib_LargeIntegerArgumentsTest extends TestBase {

	private static final String S = "local s, maxi, mini = 'hello', math.maxinteger, math.mininteger\n";

	@Test
	public void test_byte() throws Exception {
		String program = S + "return select('#', s:byte(2^31)), select('#', s:byte(maxi)),\n"
				+ "  table.concat({ s:byte(1, 2^40) }, ' '), table.concat({ s:byte(-2^40, 2) }, ' '), s:byte(mini, 1)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 0L, 0L, "104 101 108 108 111", "104 101", 104L });
	}

	@Test
	public void test_find() throws Exception {
		String program = S + "local a, b = s:find('l', -2^40)\n"
				+ "local c, d = s:find('l', mini, true)\n"
				+ "return s:find('l', maxi), a, b, s:find('', 2^32), c, d, s:find('', 7)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { null, 3L, 3L, null, 3L, 3L, null });
	}

	@Test
	public void test_match() throws Exception {
		String program = S + "return s:match('l', -2^40), s:match('.', maxi), s:match('', 6), s:match('', 7),\n"
				+ "  s:match('()', 2^32), s:match('(h)', mini)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "l", null, "", null, null, "h" });
	}

	@Test
	public void test_gsub_count() throws Exception {
		String program = S + "local a, an = s:gsub('l', 'L', maxi)\n"
				+ "local b, bn = s:gsub('l', 'L', 2^32 + 1)\n"
				+ "local c, cn = s:gsub('l', 'L', mini)\n"
				+ "local d, dn = s:gsub('l', 'L', -2^32 + 1)\n"
				+ "return a, an, b, bn, c, cn, d, dn";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "heLLo", 2L, "heLLo", 2L, "hello", 0L, "hello", 0L });
	}

	@Test
	public void test_rep_count_below_one() throws Exception {
		String program = S + "return ('x'):rep(mini), ('x'):rep(-2^32 + 3), ('x'):rep(-2^32 + 3, ',')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "", "", "" });
	}

	@Test
	public void test_rep_count_beyond_the_length_limit() throws Exception {
		// Rembulan's own limit (ByteString.MAX_LENGTH); PUC-Lua tries to allocate the string
		String program = S + "local ok1, e1 = pcall(string.rep, 'x', 2^40)\n"
				+ "local ok2, e2 = pcall(string.rep, 'x', maxi, ',')\n"
				+ "return ok1, e1, ok2, e2, (''):rep(maxi), (''):rep(2^40, '')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { false, "resulting string too large", false,
				"resulting string too large", "", "" });
	}

	@Test
	public void test_select() throws Exception {
		String program = S + "local ok, e = pcall(select, -2^40, 'a')\n"
				+ "return select('#', select(maxi, 'a', 'b')), select('#', select(2^31, 'a')), ok, e,\n"
				+ "  select(-1, 'a', 'b')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 0L, 0L, false,
				"bad argument #1 to 'select' (index out of range)", "b" });
	}

}
