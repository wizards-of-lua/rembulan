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
 * The line breaks {@code \n}, {@code \r}, {@code \r\n} and {@code \n\r} and the whitespace
 * {@code \v} in a chunk, as in Lua 5.3 (issue #94). The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class LuaCompiler_LineBreaksTest extends TestBase {

	private static final String LINES = "a = 1 -- c\nb = [=[\nhi\n]=]\ny = '\\\nz'\n--[[\n\n]]\n"
			+ "local ok, msg = pcall(function() error('L') end)\n"
			+ "return msg, b, y";

	@Test
	public void test_vertical_tab_is_whitespace() throws Exception {
		String program = "x \u000b\f = \t\r 'a' \u000b\f\f\nreturn x, 1\u000b";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "a", 1L });
	}

	@Test
	public void test_line_breaks_in_long_strings() throws Exception {
		String program = "return [[\r\nhi\r\n]], [[\n\rx]], [[a\rb\r\nc\n\rd\n\ne]]";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "hi\n", "x", "a\nb\nc\nd\n\ne" });
	}

	@Test
	public void test_escaped_line_breaks() throws Exception {
		String program = "return 'a\\\rb', 'a\\\n\rb', 'a\\\r\nb', 'a\\\nb'";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "a\nb", "a\nb", "a\nb", "a\nb" });
	}

	@Test
	public void test_line_numbers_with_cr() throws Exception {
		Object[] actual = run(LINES.replace("\n", "\r"));
		assertThat(actual).isEqualTo(new Object[] { "LuaProgramChunk:10: L", "hi\n", "\nz" });
	}

	@Test
	public void test_line_numbers_with_crlf() throws Exception {
		Object[] actual = run(LINES.replace("\n", "\r\n"));
		assertThat(actual).isEqualTo(new Object[] { "LuaProgramChunk:10: L", "hi\n", "\nz" });
	}

	@Test
	public void test_line_numbers_with_lf() throws Exception {
		Object[] actual = run(LINES);
		assertThat(actual).isEqualTo(new Object[] { "LuaProgramChunk:10: L", "hi\n", "\nz" });
	}

	@Test
	public void test_line_numbers_with_lfcr() throws Exception {
		Object[] actual = run(LINES.replace("\n", "\n\r"));
		assertThat(actual).isEqualTo(new Object[] { "LuaProgramChunk:10: L", "hi\n", "\nz" });
	}

}
