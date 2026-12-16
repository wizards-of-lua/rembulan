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
 * A malformed pattern gives the error message of Lua 5.3, and a match fails with "pattern too
 * complex" in more than 200 nested matches, which Lua counts for captures and repetitions
 * (issue #99). The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class StringPattern_ErrorMessageTest extends TestBase {

	/** The error of each pattern, or its result, one per line. */
	private static final String ERRORS = "local function errors(s, ...)\n"
			+ "  local t = {}\n"
			+ "  for _, p in ipairs{...} do\n"
			+ "    local ok, e = pcall(string.find, s, p)\n"
			+ "    t[#t + 1] = p .. ' ' .. tostring(e)\n"
			+ "  end\n"
			+ "  return table.concat(t, '\\n')\n"
			+ "end\n";

	private String run1(String program) throws Exception {
		return String.valueOf(run(ERRORS + program)[0]);
	}

	@Test
	public void test_messages() throws Exception {
		String program = "return errors('a', '(.', '(()', '.)', '[a', '[]', '[^]', '[%', '[a-', '%f[a', '%',\n"
				+ "  '[a]%', '%b', '%ba', '(%1)', '((a)%1)', '%9', '%f', '(()%2)')";
		assertThat(run1(program)).isEqualTo("(. unfinished capture\n"
				+ "(() unfinished capture\n"
				+ ".) invalid pattern capture\n"
				+ "[a malformed pattern (missing ']')\n"
				+ "[] malformed pattern (missing ']')\n"
				+ "[^] malformed pattern (missing ']')\n"
				+ "[% malformed pattern (missing ']')\n"
				+ "[a- malformed pattern (missing ']')\n"
				+ "%f[a malformed pattern (missing ']')\n"
				+ "% malformed pattern (ends with '%')\n"
				+ "[a]% malformed pattern (ends with '%')\n"
				+ "%b malformed pattern (missing arguments to '%b')\n"
				+ "%ba malformed pattern (missing arguments to '%b')\n"
				+ "(%1) invalid capture index %1\n"
				+ "((a)%1) invalid capture index %1\n"
				+ "%9 invalid capture index %9\n"
				+ "%f missing '[' after '%f' in pattern\n"
				+ "(()%2) nil");
	}

	@Test
	public void test_too_many_captures() throws Exception {
		String program = "return errors('a', string.rep('()', 32), string.rep('()', 33), string.rep('(', 33) .. 'a')";
		assertThat(run1(program)).isEqualTo(string("()", 32) + " 1\n"
				+ string("()", 33) + " too many captures\n"
				+ string("(", 33) + "a too many captures");
	}

	@Test
	public void test_pattern_too_complex() throws Exception {
		String program = "local s, ab = string.rep('a', 400), string.rep('ab', 400)\n"
				+ "local t = {}\n"
				+ "for _, p in ipairs{'.?', 'a*b', 'a+b', 'a-b'} do\n"
				+ "  local subject = p == '.?' and s or ab\n"
				+ "  local ok1 = pcall(string.match, subject, string.rep(p, 199))\n"
				+ "  local ok2, e = pcall(string.match, subject, string.rep(p, 200))\n"
				+ "  t[#t + 1] = p .. ' ' .. tostring(ok1) .. ' ' .. tostring(ok2) .. ' ' .. e\n"
				+ "end\n"
				+ "return table.concat(t, '\\n')";
		assertThat(run1(program)).isEqualTo(".? true false pattern too complex\n"
				+ "a*b true false pattern too complex\n"
				+ "a+b true false pattern too complex\n"
				+ "a-b true false pattern too complex");
	}

	@Test
	public void test_nested_matches_count_as_in_lua() throws Exception {
		// captures count, plain characters, frontiers and repetitions that match nothing don't
		String program = "local s = string.rep('a', 400)\n"
				+ "local function nested(n)\n"
				+ "  return string.rep('(a', 16) .. string.rep('a?', n) .. string.rep(')', 16)\n"
				+ "end\n"
				+ "return select(2, pcall(string.find, s, nested(167))),\n"
				+ "  select(2, pcall(string.find, s, nested(168))),\n"
				+ "  #string.match(s, string.rep('a', 260)), string.match(s, string.rep('x?', 260)),\n"
				+ "  string.match(s, string.rep('%f[a]', 260))";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 1L, "pattern too complex", 260L, "", "" });
	}

	private static String string(String s, int n) {
		StringBuilder result = new StringBuilder();
		for (int i = 0; i < n; i++) {
			result.append(s);
		}
		return result.toString();
	}

}
