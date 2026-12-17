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
 * A long string or comment that the input ends in is the lexical error of PUC-Lua's lexer, with
 * the line where it begins (issue #169). The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class UnfinishedLongBracketTest extends TestBase {

	/** The error that loading {@code source} as the chunk "t" gives. */
	private static LoaderException errorOf(String source) {
		try {
			CompilerChunkLoader.of(compilerSettings(), "UnfinishedLongBracketTest")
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
	public void test_an_unfinished_long_string() throws Exception {
		assertThat(loadError("x = [[abc")).isEqualTo("t:1: unfinished long string (starting at line 1) near <eof>");
		assertThat(loadError("return [[\n\n")).isEqualTo("t:3: unfinished long string (starting at line 1) near <eof>");
		assertThat(loadError("x = 1\ny = [==[abc]]\n]=]"))
				.isEqualTo("t:3: unfinished long string (starting at line 2) near <eof>");
		assertThat(loadError("x = [=[abc]=")).isEqualTo("t:1: unfinished long string (starting at line 1) near <eof>");
	}

	@Test
	public void test_an_unfinished_long_comment() throws Exception {
		assertThat(loadError("x = 1\n--[[ abc\n\n"))
				.isEqualTo("t:4: unfinished long comment (starting at line 2) near <eof>");
		assertThat(loadError("--[=[\n x")).isEqualTo("t:2: unfinished long comment (starting at line 1) near <eof>");
		assertThat(loadError("--[[ x ]=]")).isEqualTo("t:1: unfinished long comment (starting at line 1) near <eof>");
	}

	@Test
	public void test_finished_long_brackets() throws Exception {
		assertThat(run("--[==[ ]] ]=] ]==] return [=[\na]]b]=], [[]]")).containsExactly("a]]b", "");
	}

	/** For a console that reads more lines: the input may go on. */
	@Test
	public void test_partial_input() throws Exception {
		assertThat(errorOf("x = [[abc").isPartialInputError()).isTrue();
		assertThat(errorOf("--[[ x\n").isPartialInputError()).isTrue();
	}

}
