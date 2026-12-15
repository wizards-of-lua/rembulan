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
 * string.gmatch with matches of the empty string, as in Lua 5.3 (issue #85): the empty string right
 * after a match is no match. The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class StringLib_GMatchEmptyMatchTest extends TestBase {

	private static final String ALL = "local function all(s, p)\n"
			+ "  local t = {}\n"
			+ "  for a, b in string.gmatch(s, p) do\n"
			+ "    t[#t + 1] = b and (a .. ':' .. b) or ('[' .. a .. ']')\n"
			+ "  end\n"
			+ "  return table.concat(t, ' ')\n"
			+ "end\n";

	@Test
	public void test_the_empty_string_right_after_a_match_is_no_match() throws Exception {
		String program = ALL + "return all('abc,de', '%w*'), all(' a b ', '%s*'), all('a,,b', ',*')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "[abc] [de]", "[ ] [ ] [ ]", "[] [,,] []" });
	}

	@Test
	public void test_position_captures_around_the_spaces() throws Exception {
		String program = ALL + "return all('ab  cd e', '()%s*()')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "1:1 2:2 3:5 6:6 7:8 9:9" });
	}

	@Test
	public void test_the_empty_pattern_matches_between_the_characters() throws Exception {
		String program = ALL + "return all('abc', ''), all('abc', 'x*'), all('', 'x*'), all('abc', '()')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "[] [] [] []", "[] [] [] []", "[]", "[1] [2] [3] [4]" });
	}

	@Test
	public void test_matches_that_are_not_empty() throws Exception {
		String program = ALL + "return all('hello world', '%a+')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "[hello] [world]" });
	}

}
