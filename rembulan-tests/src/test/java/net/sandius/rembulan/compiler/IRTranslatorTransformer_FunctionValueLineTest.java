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
 * The line of a function value in the code is where it starts, the line of its keyword
 * {@code function}, not the line where the function is defined (its {@code linedefined}, the
 * line of its parameter list, issue #124): the stores of an assignment whose last value is a
 * function are at the first. (Lua 5.3 has them at the line of the function's {@code end}.)
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class IRTranslatorTransformer_FunctionValueLineTest extends TestBase {

	private static final String NEWINDEX_ERROR =
			"local t = setmetatable({}, {__newindex = function() error('boom', 2) end})\n";

	@Test
	public void test_store_of_a_function() throws Exception {
		Object[] actual = run(NEWINDEX_ERROR
				+ "return select(2, pcall(function()\n"
				+ "  t.x = function\n"
				+ "  ()\n"
				+ "  end\n"
				+ "end))");
		assertThat(actual).containsExactly("LuaProgramChunk:3: boom");
	}

	@Test
	public void test_store_of_a_list_that_ends_with_a_function() throws Exception {
		Object[] actual = run(NEWINDEX_ERROR
				+ "return select(2, pcall(function()\n"
				+ "  t.y = 1, function\n"
				+ "  ()\n"
				+ "  end\n"
				+ "end))");
		assertThat(actual).containsExactly("LuaProgramChunk:3: boom");
	}

}
