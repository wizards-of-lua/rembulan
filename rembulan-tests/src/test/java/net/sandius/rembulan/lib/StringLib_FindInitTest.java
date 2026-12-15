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
 * Where string.find starts, as in Lua 5.3: a start after the end of the string plus one finds
 * nothing, whatever the pattern (issue #79).
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class StringLib_FindInitTest extends TestBase {

	@Test
	public void test_a_start_after_the_end_finds_nothing_with_plain() throws Exception {
		String program = "return string.find('abc', '', 10, true)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { null });
	}

	@Test
	public void test_a_start_after_the_end_finds_nothing_without_specials() throws Exception {
		String program = "return string.find('abc', '', 10), string.find('abc', 'c', 10)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { null, null });
	}

	@Test
	public void test_a_start_after_the_end_finds_nothing_with_a_pattern() throws Exception {
		String program = "return string.find('abc', '()', 10)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { null });
	}

	@Test
	public void test_a_start_after_the_end_of_the_empty_string_finds_nothing() throws Exception {
		String program = "return string.find('', '', 2)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { null });
	}

	@Test
	public void test_a_start_right_after_the_end_finds_the_empty_string() throws Exception {
		String program = "local a, b = string.find('abc', '', 4)\n"
				+ "local c, d = string.find('abc', '', 4, true)\n"
				+ "local e, f, g = string.find('abc', '()', 4)\n"
				+ "return a, b, c, d, e, f, g";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 4L, 3L, 4L, 3L, 4L, 3L, 4L });
	}

	@Test
	public void test_a_negative_start_counts_from_the_end() throws Exception {
		String program = "local a, b = string.find('abcabc', 'b', -2)\n"
				+ "local c, d = string.find('abc', 'a', -10)\n"
				+ "return a, b, c, d";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 5L, 5L, 1L, 1L });
	}

	@Test
	public void test_match_agrees_with_find() throws Exception {
		String program = "return string.match('abc', '', 10), string.match('abc', '()', 4)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { null, 4L });
	}

}
