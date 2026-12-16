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

package net.sandius.rembulan.compiler;

import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * The escape {@code \z} skips the whitespace that follows it, line breaks included, and the next
 * character belongs to the string, as in Lua 5.3 (issue #88). The expected values are PUC-Lua
 * 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class StringLiteral_SkipWhitespaceTest extends TestBase {

	@Test
	public void test_the_character_after_the_whitespace_stays() throws Exception {
		String program = "return \"x\\z  y\", \"a\\z\n       b\"";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "xy", "ab" });
	}

	@Test
	public void test_an_escape_after_the_whitespace() throws Exception {
		String program = "return \"\\65\\z\n       \\66\", \"1\\z\t\\z\n  2\",\n"
				+ "  string.byte(\"\\x7F\\z\n     \\xC2\\x80\", 1, -1)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "AB", "12", 0x7FL, 0xC2L, 0x80L });
	}

	@Test
	public void test_a_quotation_mark_after_the_whitespace() throws Exception {
		String program = "return 'q\\z  \"', \"w\\z\n'\"";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "q\"", "w'" });
	}

	@Test
	public void test_nothing_after_the_escape() throws Exception {
		String program = "return \"\\z\", #\"\\z   \", \"a\\z\"";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "", 0L, "a" });
	}

}
