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
 * A short comment ends at a line break or at the end of the chunk, also right after its
 * {@code --} (issue #145). The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class ShortCommentTest extends TestBase {

	/** The error message of loading {@code source} as the chunk "t". */
	private static String loadError(String source) {
		try {
			CompilerChunkLoader.of(compilerSettings(), "ShortCommentTest")
					.loadTextChunk(new Variable(new DefaultTable()), "t", source);
		}
		catch (LoaderException ex) {
			return ex.getLuaStyleErrorMessage();
		}
		throw new AssertionError("compiles: " + source);
	}

	@Test
	public void test_an_empty_comment_at_the_end() throws Exception {
		assertThat(run("return 1 --")).containsExactly(1L);
		assertThat(run("return 1\n--")).containsExactly(1L);
		assertThat(run("return 1 - -1 --")).containsExactly(2L);
		assertThat(run("--")).isEmpty();
		assertThat(run("-- c\n--")).isEmpty();
	}

	@Test
	public void test_a_comment_at_the_end() throws Exception {
		assertThat(run("return 1 -- c")).containsExactly(1L);
		assertThat(run("return 1 ---")).containsExactly(1L);
		assertThat(run("return --\n 2 --")).containsExactly(2L);
	}

	@Test
	public void test_an_opening_bracket_that_is_no_long_bracket() throws Exception {
		assertThat(run("return 1 --[")).containsExactly(1L);
		assertThat(run("return 2 --[=")).containsExactly(2L);
		assertThat(run("return 3 --[==x")).containsExactly(3L);
		assertThat(run("return 4 --[=\n")).containsExactly(4L);
	}

	@Test
	public void test_an_unfinished_long_comment_is_still_an_error() throws Exception {
		assertThat(loadError("return 1 --[[ x")).startsWith("t:1:");
		assertThat(loadError("return 1 --[=[ x ]]")).startsWith("t:1:");
		assertThat(loadError("return 1 --[[\n")).startsWith("t:2:");
	}

}
