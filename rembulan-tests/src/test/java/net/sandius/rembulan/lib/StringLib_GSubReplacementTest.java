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
 * The escapes of string.gsub's replacement string, as in Lua 5.3 (issue #83): {@code %0} ...
 * {@code %9} for a capture that exists and {@code %%}; any other {@code %} is an error. The
 * expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class StringLib_GSubReplacementTest extends TestBase {

	@Test
	public void test_a_capture_the_pattern_does_not_have_is_an_error() throws Exception {
		String program = "local a, b = pcall(string.gsub, 'alo', '(%a)', '%2')\n"
				+ "local c, d = pcall(string.gsub, 'alo', '(a)(l)', '%3')\n"
				+ "local e, f = pcall(string.gsub, 'alo', '%a', '%2')\n"
				+ "return a, b, c, d, e, f";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { false, "invalid capture index %2", false,
				"invalid capture index %3", false, "invalid capture index %2" });
	}

	@Test
	public void test_a_percent_before_another_character_is_an_error() throws Exception {
		String program = "return pcall(string.gsub, 'alo', '.', '%x')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { false, "invalid use of '%' in replacement string" });
	}

	@Test
	public void test_a_percent_at_the_end_is_an_error() throws Exception {
		String program = "return pcall(string.gsub, 'alo', '.', 'x%')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { false, "invalid use of '%' in replacement string" });
	}

	@Test
	public void test_without_a_match_the_replacement_is_not_used() throws Exception {
		String program = "return string.gsub('alo', 'z', '%x')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "alo", 0L });
	}

	@Test
	public void test_the_valid_escapes() throws Exception {
		String program = "local a, n = string.gsub('alo', '%a', '%%')\n"
				+ "local b, m = string.gsub('alo', '(%a)', '<%1%0>')\n"
				+ "local c, k = string.gsub('alo', '%a', '<%1>')\n"
				+ "local d, j = string.gsub('alo', '()a', '%1')\n"
				+ "return a, n, b, m, c, k, d, j";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "%%%", 3L, "<aa><ll><oo>", 3L, "<a><l><o>", 3L, "1lo", 1L });
	}

}
