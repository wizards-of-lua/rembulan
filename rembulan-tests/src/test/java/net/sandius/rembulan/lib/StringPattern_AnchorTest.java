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
 * A pattern starting with {@code '^'}, as in Lua 5.3 (issue #84): string.find and string.match
 * anchor it where the search starts ({@code init}), string.gsub at the start of the string, once.
 * The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class StringPattern_AnchorTest extends TestBase {

	@Test
	public void test_find_anchors_at_init() throws Exception {
		String program = "local a, b = string.find('bba', '^a', 3)\n"
				+ "local c, d = string.find('abc', '^b', -2)\n"
				+ "local e, f, g = string.find('abc', '^(b)', 2)\n"
				+ "return a, b, c, d, e, f, g";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 3L, 3L, 2L, 2L, 2L, 2L, "b" });
	}

	@Test
	public void test_find_does_not_search_on_after_init() throws Exception {
		String program = "local a = string.find('abc', '^b')\n"
				+ "local b = string.find('xab', '^b', 2)\n"
				+ "local c, d = string.find('aaab', '^a*b', 2)\n"
				+ "return a, b, c, d";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { null, null, 2L, 4L });
	}

	@Test
	public void test_match_anchors_at_init() throws Exception {
		String program = "return string.match('bba', '^a', 3), string.match('abc', '^()', 3)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "a", 3L });
	}

	@Test
	public void test_an_empty_anchored_match_right_after_the_end() throws Exception {
		String program = "local a, b = string.find('abc', '^', 4)\n"
				+ "local c = string.find('abc', '^', 5)\n"
				+ "return a, b, c";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 4L, 3L, null });
	}

	@Test
	public void test_gsub_replaces_an_anchored_match_once() throws Exception {
		String program = "local a, n = string.gsub('aaa', '^a', 'x')\n"
				+ "local b, m = string.gsub('baa', '^a', 'x')\n"
				+ "local c, k = string.gsub('aaa', '^a', 'x', 0)\n"
				+ "local d, j = string.gsub('abc', '^', 'x')\n"
				+ "return a, n, b, m, c, k, d, j";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "xaa", 1L, "baa", 0L, "aaa", 0L, "xabc", 1L });
	}

	@Test
	public void test_gsub_with_an_anchored_pattern_and_a_replacement_function_that_yields() throws Exception {
		// the same result as without the yield
		String program = "local co = coroutine.wrap(function()\n"
				+ "  return string.gsub('aaa', '^a', function(m) coroutine.yield() return '<' .. m .. '>' end)\n"
				+ "end)\n"
				+ "local r, n\n"
				+ "repeat r, n = co() until r ~= nil\n"
				+ "return r, n";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "<a>aa", 1L });
	}

}
