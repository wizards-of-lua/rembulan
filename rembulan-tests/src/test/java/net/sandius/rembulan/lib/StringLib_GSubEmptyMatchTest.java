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
 * string.gsub with matches of the empty string, as in Lua 5.3 (issue #82): the character after an
 * empty match stays in the result, and the empty string right after a match is no match. The
 * expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class StringLib_GSubEmptyMatchTest extends TestBase {

	@Test
	public void test_the_empty_pattern_matches_between_the_characters() throws Exception {
		String program = "return string.gsub('abc', '', '-')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "-a-b-c-", 4L });
	}

	@Test
	public void test_a_position_capture_keeps_the_characters() throws Exception {
		String program = "local a, n = string.gsub('abc', '()', '%1')\n"
				+ "local b, m = string.gsub('abc', '()', function(p) return p end)\n"
				+ "return a, n, b, m";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "1a2b3c4", 4L, "1a2b3c4", 4L });
	}

	@Test
	public void test_an_anchor_or_a_frontier_keeps_the_first_character() throws Exception {
		String program = "local a, n = string.gsub('abc', '^', '>')\n"
				+ "local b, m = string.gsub('abc', '%f[%w]', '|')\n"
				+ "local c, k = string.gsub('(abc', '^(^?)', '%1()', 1)\n"
				+ "return a, n, b, m, c, k";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { ">abc", 1L, "|abc", 1L, "()(abc", 1L });
	}

	@Test
	public void test_the_empty_string_right_after_a_match_is_no_match() throws Exception {
		String program = "local a, n = string.gsub('abc', '%w*', '-')\n"
				+ "local b, m = string.gsub('a,b,,c', ',*', '|')\n"
				+ "local c, k = string.gsub('abc', 'b*', '-')\n"
				+ "return a, n, b, m, c, k";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "-", 1L, "|a|b|c|", 4L, "-a-c-", 3L });
	}

	@Test
	public void test_the_limit_counts_only_the_replacements() throws Exception {
		String program = "local a, n = string.gsub('abc', '', '-', 2)\n"
				+ "local b, m = string.gsub('', '', 'x')\n"
				+ "return a, n, b, m";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "-a-bc", 2L, "x", 1L });
	}

	@Test
	public void test_a_replacement_function_that_yields() throws Exception {
		// the same results as without the yield
		String program = "local function gsub(s, p)\n"
				+ "  local co = coroutine.wrap(function()\n"
				+ "    return string.gsub(s, p, function(m) coroutine.yield() return '<' .. m .. '>' end)\n"
				+ "  end)\n"
				+ "  local r, n\n"
				+ "  repeat r, n = co() until r ~= nil\n"
				+ "  return r .. ' ' .. n\n"
				+ "end\n"
				+ "return gsub('abc', '%w*'), gsub('ab', '')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "<abc> 1", "<>a<>b<> 3" });
	}

}
