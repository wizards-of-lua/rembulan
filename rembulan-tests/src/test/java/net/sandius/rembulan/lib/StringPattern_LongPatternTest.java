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
 * A long pattern doesn't raise "stack overflow" (issue #147): as Lua 5.3, the matcher goes on
 * to the next pattern item in a loop after an item that matches in one way only (a character,
 * {@code %b}, {@code %f}, a back reference, a repetition that matches nothing), and nests a match
 * only for captures and for the repetitions that try several lengths. The expected values are
 * PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class StringPattern_LongPatternTest extends TestBase {

	private static final String N = "local n = 50000\n";

	@Test
	public void test_characters() throws Exception {
		Object[] actual = run(N + "return string.find(string.rep('a', n), string.rep('a', n - 1) .. '.')");
		assertThat(actual).isEqualTo(new Object[] { 1L, 50000L });
	}

	@Test
	public void test_an_escaped_literal() throws Exception {
		Object[] actual = run("local lit = string.rep('x.', 15000)\n"
				+ "local pat = lit:gsub('%p', '%%%0')\n"
				+ "return string.find('<' .. lit .. '>', pat)");
		assertThat(actual).isEqualTo(new Object[] { 2L, 30001L });
	}

	@Test
	public void test_repetitions_that_match_nothing() throws Exception {
		Object[] actual = run(N + "return string.match('', string.rep('x?', n)), string.match('', string.rep('x*', n)),"
				+ " string.match('', string.rep('x-', n))");
		assertThat(actual).isEqualTo(new Object[] { "", "", "" });
	}

	@Test
	public void test_frontiers_balances_and_back_references() throws Exception {
		Object[] actual = run(N + "local s = string.gsub('ab', string.rep('%f[a]', n) .. 'a', '-')\n"
				+ "local i, j = string.find(string.rep('()', n), string.rep('%b()', n))\n"
				+ "local k, l, c = string.find(string.rep('a', n + 1), '(a)' .. string.rep('%1', n))\n"
				+ "return s, i, j, k, l, c");
		assertThat(actual).isEqualTo(new Object[] { "-b", 1L, 100000L, 1L, 50001L, "a" });
	}

	@Test
	public void test_gmatch() throws Exception {
		Object[] actual = run(N + "local c = 0\n"
				+ "for m in string.gmatch(string.rep('ab', 3) .. string.rep('a', n), string.rep('a', n)) do\n"
				+ "  c = c + 1\n"
				+ "end\n"
				+ "return c");
		assertThat(actual).isEqualTo(new Object[] { 1L });
	}

}
