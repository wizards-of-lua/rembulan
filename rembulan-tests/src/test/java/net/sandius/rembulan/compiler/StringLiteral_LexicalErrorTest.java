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

import net.sandius.rembulan.Variable;
import net.sandius.rembulan.impl.DefaultTable;
import net.sandius.rembulan.load.LoaderException;
import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * The escape {@code \z} skips all whitespace, {@code \v} included; the errors in a string
 * literal have the line where they are (that of the escape sequence, or of the line break
 * that ends an unfinished string) and the messages of PUC-Lua's lexer (issue #153). The
 * expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class StringLiteral_LexicalErrorTest extends TestBase {

	/** The error that loading {@code source} as the chunk "t" gives. */
	private static LoaderException errorOf(String source) {
		try {
			CompilerChunkLoader.of(compilerSettings(), "StringLiteral_LexicalErrorTest")
					.loadTextChunk(new Variable(new DefaultTable()), "t", source);
		}
		catch (LoaderException ex) {
			return ex;
		}
		throw new AssertionError("compiles: " + source);
	}

	private static String loadError(String source) {
		return errorOf(source).getLuaStyleErrorMessage();
	}

	@Test
	public void test_skip_whitespace_with_vertical_tabs() throws Exception {
		String program = "return 'a\\z\u000b\n b', 'a\\z\f\u000b\t \n\u000b b', 'a\\z\r\n\u000b b',"
				+ " 'a\\z\n\r\u000b b', \"a\\z\u000b\n\", 'a\\z\u000b\n\u000b\n\u000bb', 'c'";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "ab", "ab", "ab", "ab", "a", "ab", "c" });
	}

	@Test
	public void test_skip_whitespace_only() throws Exception {
		// not whitespace in Lua
		assertThat(run("return 'a\\z\u001cb', 'a\\z\u001fb'")).isEqualTo(new Object[] { "a\u001cb", "a\u001fb" });
	}

	@Test
	public void test_escape_errors_have_the_line_of_the_escape() throws Exception {
		assertThat(loadError("x = 'a\\\n\\300'")).isEqualTo("t:2: decimal escape too large near ''a\n\\300''");
		assertThat(loadError("x = 'a\\z\n\n  \\u{110000}'"))
				.isEqualTo("t:3: UTF-8 value too large near ''a\\u{110000'");
		assertThat(loadError("x = 'a\\z\u000b\n\u000b\n\u000b\\300'"))
				.isEqualTo("t:3: decimal escape too large near ''a\\300''");
		assertThat(loadError("x = 'a\\\n\\\n\\xZZ'"))
				.isEqualTo("t:3: hexadecimal digit expected near ''a\n\n\\xZ'");
		assertThat(loadError("x = 'a\\\r\n\\xZZ'")).isEqualTo("t:2: hexadecimal digit expected near ''a\n\\xZ'");
		assertThat(loadError("x = 'a\\z\n\n  \\q'")).isEqualTo("t:3: invalid escape sequence near ''a\\q'");
	}

	@Test
	public void test_decimal_escape_errors() throws Exception {
		assertThat(loadError("x = '\\300abc'")).isEqualTo("t:1: decimal escape too large near ''\\300a'");
		assertThat(loadError("x = '\\25600'")).isEqualTo("t:1: decimal escape too large near ''\\2560'");
		assertThat(loadError("x = 'ab\\256'")).isEqualTo("t:1: decimal escape too large near ''ab\\256''");
	}

	@Test
	public void test_hexadecimal_escape_errors() throws Exception {
		assertThat(loadError("x = 'ab\\xg0'")).isEqualTo("t:1: hexadecimal digit expected near ''ab\\xg'");
		assertThat(loadError("x = 'ab\\x0g'")).isEqualTo("t:1: hexadecimal digit expected near ''ab\\x0g'");
		assertThat(loadError("x = 'ab\\x'")).isEqualTo("t:1: hexadecimal digit expected near ''ab\\x''");
		assertThat(loadError("x = 'ab\\x\n'")).isEqualTo("t:1: hexadecimal digit expected near ''ab\\x\n'");
		assertThat(loadError("x = 'ab\\x")).isEqualTo("t:1: hexadecimal digit expected near ''ab\\x'");
	}

	@Test
	public void test_utf8_escape_errors() throws Exception {
		assertThat(loadError("x = 'ab\\u{11FFFF}'")).isEqualTo("t:1: UTF-8 value too large near ''ab\\u{11FFFF'");
		assertThat(loadError("x = 'ab\\u12'")).isEqualTo("t:1: missing '{' near ''ab\\u1'");
		assertThat(loadError("x = 'ab\\u{12'")).isEqualTo("t:1: missing '}' near ''ab\\u{12''");
		assertThat(loadError("x = 'ab\\u{12x'")).isEqualTo("t:1: missing '}' near ''ab\\u{12x'");
		assertThat(loadError("x = 'ab\\u{}'")).isEqualTo("t:1: hexadecimal digit expected near ''ab\\u{}'");
		assertThat(loadError("x = 'ab\\u{41\n}'")).isEqualTo("t:1: missing '}' near ''ab\\u{41\n'");
	}

	@Test
	public void test_invalid_escape_sequence() throws Exception {
		assertThat(loadError("x = 'ab\\q'")).isEqualTo("t:1: invalid escape sequence near ''ab\\q'");
	}

	/** As in PUC-Lua, the message shows the text up to its first zero byte. */
	@Test
	public void test_text_with_a_zero_byte() throws Exception {
		assertThat(loadError("x = 'a\u0000b\\xZZ'")).isEqualTo("t:1: hexadecimal digit expected near ''a'");
		assertThat(loadError("x = '\\0\\300'")).isEqualTo("t:1: decimal escape too large near '''");
	}

	@Test
	public void test_unfinished_string_at_a_line_break() throws Exception {
		assertThat(loadError("x = 'abc\n")).isEqualTo("t:1: unfinished string near ''abc'");
		assertThat(loadError("x = \"abc\n\"")).isEqualTo("t:1: unfinished string near '\"abc'");
		assertThat(loadError("x = 1\ny = 'abc\nz = 1")).isEqualTo("t:2: unfinished string near ''abc'");
		assertThat(loadError("x = 'a\\\nb\n'")).isEqualTo("t:2: unfinished string near ''a\nb'");
		assertThat(loadError("x = 'abc\r\n")).isEqualTo("t:1: unfinished string near ''abc'");
		assertThat(loadError("x = '\n")).isEqualTo("t:1: unfinished string near '''");
	}

	@Test
	public void test_unfinished_string_at_the_end() throws Exception {
		assertThat(loadError("x = 'abc")).isEqualTo("t:1: unfinished string near <eof>");
		assertThat(loadError("x = '")).isEqualTo("t:1: unfinished string near <eof>");
		assertThat(loadError("x = 'ab\\")).isEqualTo("t:1: unfinished string near <eof>");
		assertThat(loadError("x = 'ab\\'")).isEqualTo("t:1: unfinished string near <eof>");
		assertThat(loadError("x = 'ab\\\n")).isEqualTo("t:2: unfinished string near <eof>");
		assertThat(loadError("x = 'a\\z  \n  \n")).isEqualTo("t:3: unfinished string near <eof>");
	}

	/** For a console that reads more lines: only an error at the end of the input is partial. */
	@Test
	public void test_partial_input() throws Exception {
		assertThat(errorOf("x = 'abc").isPartialInputError()).isTrue();
		assertThat(errorOf("x = 'ab\\\n").isPartialInputError()).isTrue();
		assertThat(errorOf("x = 'abc\n").isPartialInputError()).isFalse();
		assertThat(errorOf("x = 'ab\\x").isPartialInputError()).isFalse();
	}

}
