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
 * In {@code string.gmatch}, a {@code ^} at the start of the pattern is no anchor but an ordinary
 * character, as in Lua 5.3 (issue #143); the other pattern functions still anchor. The expected
 * values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class StringLib_GMatchCaretTest extends TestBase {

	private static final String ALL = "local function all(s, p)\n"
			+ "  local t = {}\n"
			+ "  for m in string.gmatch(s, p) do\n"
			+ "    t[#t + 1] = '[' .. m .. ']'\n"
			+ "  end\n"
			+ "  return table.concat(t)\n"
			+ "end\n";

	@Test
	public void test_a_leading_caret_is_a_character() throws Exception {
		String program = ALL + "return all('hello', '^h'), all('^a^b', '^.'), all('ab', '^'), all('a^^b', '^+')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "", "[^a][^b]", "", "[^^]" });
	}

	@Test
	public void test_a_leading_caret_with_captures() throws Exception {
		String program = ALL + "return all('x^1 ^2', '^(%d)'), all('^^', '^*')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "[1][2]", "[^^]" });
	}

	@Test
	public void test_the_other_functions_still_anchor() throws Exception {
		Object[] actual = run("return string.find('ab', '^b'), string.match('ab', '^a'),"
				+ " string.gsub('aa', '^a', '-')");
		assertThat(actual).isEqualTo(new Object[] { null, "a", "-a", 1L });
	}

}
