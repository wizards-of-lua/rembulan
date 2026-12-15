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
 * The pattern item {@code %bxy}, as in Lua 5.3: {@code x} and {@code y} may be the same character
 * (issue #86). The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class StringPattern_BalanceTest extends TestBase {

	@Test
	public void test_balanced_parentheses() throws Exception {
		String program = "local a, b = string.find('x((a)b)', '%b()')\n"
				+ "local c, d = string.find('((a)', '%b()')\n"
				+ "return a, b, c, d";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 2L, 7L, 2L, 4L });
	}

	@Test
	public void test_the_same_character_as_both_delimiters() throws Exception {
		String program = "local a, n = string.gsub(\"alo 'oi' alo\", \"%b''\", '\"')\n"
				+ "local b, m = string.gsub(\"a 'b' 'c' d\", \"%b''\", '#')\n"
				+ "return a, n, b, m, string.match('say |hi| and |bye|', '%b||')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "alo \" alo", 1L, "a # # d", 2L, "|hi|" });
	}

	@Test
	public void test_the_same_character_as_both_delimiters_in_find() throws Exception {
		String program = "local a, b = string.find(\"'a''\", \"%b''$\")\n"
				+ "local c = string.find(\"'abc\", \"%b''\")\n"
				+ "return a, b, c";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 3L, 4L, null });
	}

}
