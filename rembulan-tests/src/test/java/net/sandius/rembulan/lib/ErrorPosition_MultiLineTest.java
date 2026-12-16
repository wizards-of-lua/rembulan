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

import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.Variable;
import net.sandius.rembulan.compiler.CompilerChunkLoader;
import net.sandius.rembulan.compiler.CompilerSettings;
import net.sandius.rembulan.env.RuntimeEnvironments;
import net.sandius.rembulan.exec.DirectCallExecutor;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.load.ChunkLoader;
import net.sandius.rembulan.runtime.LuaFunction;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A runtime error in an expression over several lines has the line that PUC-Lua 5.3 gives it
 * (issue #117): an arithmetic, bitwise or concatenation operator's line (for a chain of
 * {@code ..}, the last one's), for a call the line where the called expression starts, for
 * indexing the key's line. The expected positions are PUC-Lua 5.3.6's; with and without debug
 * hooks the same.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class ErrorPosition_MultiLineTest {

	/** The error message of running {@code program} as chunk "t" in pcall. */
	private static String errorOf(String program, CompilerSettings settings) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		ChunkLoader loader = CompilerChunkLoader.of(settings, "ErrorPosition_MultiLineTest");
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).withLoader(loader)
				.installInto(state);
		env.rawset("program", loader.loadTextChunk(new Variable(env), "t", program));
		LuaFunction main = loader.loadTextChunk(new Variable(env), "main", "return pcall(program)");
		Object[] result = DirectCallExecutor.newExecutor().call(state, main);
		assertThat(result[0]).as(program).isEqualTo(false);
		return String.valueOf(result[1]);
	}

	private static final CompilerSettings PLAIN = CompilerSettings.defaultSettings();
	private static final CompilerSettings DEBUG_HOOKS = PLAIN.withDebugHooks(true);

	/** Asserts that the error of {@code program} starts with {@code expected}, with and without debug hooks. */
	private static void assertError(String program, String expected) throws Exception {
		assertThat(errorOf(program, PLAIN)).as(program).startsWith(expected);
		assertThat(errorOf(program, DEBUG_HOOKS)).as(program + " (debug hooks)").startsWith(expected);
	}

	@Test
	public void test_arithmetic_has_the_line_of_the_operator() throws Exception {
		assertError("local t = {}\nreturn t.a\n  +\n  1",
				"t:3: attempt to perform arithmetic on a nil value");
		assertError("a = \n3\n+\n(\n4\n/\nprint)",
				"t:6: attempt to perform arithmetic on a function value");
		assertError("a = \nprint\n+\n(\n4\n/\n7)",
				"t:3: attempt to perform arithmetic on a function value");
	}

	@Test
	public void test_bitwise_operations_have_the_line_of_the_operator() throws Exception {
		assertError("return 1\n&\n{}", "t:2: attempt to perform bitwise operation on a table value");
	}

	@Test
	public void test_a_concatenation_has_the_line_of_the_last_operator_of_its_chain() throws Exception {
		assertError("local s = 'a' ..\n{}", "t:1: attempt to concatenate a table value");
		assertError("return 'x'\n..\n'y'\n..\n{}", "t:4: attempt to concatenate a table value");
		assertError("return {}\n..\n'y'\n..\n'z'", "t:4: attempt to concatenate a table value");
	}

	@Test
	public void test_a_call_has_the_line_where_the_called_expression_starts() throws Exception {
		assertError("local f\nf\n(\n1)", "t:2: attempt to call a nil value");
		assertError("local a = {x = 13}\na\n.\nx\n(\n23\n)", "t:2: attempt to call a number value");
		assertError("local o = {}\no\n:\nm\n(\n)", "t:2: attempt to call a nil value");
		// a tail call
		assertError("local f\nreturn\nf(1)", "t:3: attempt to call a nil value");
	}

	@Test
	public void test_indexing_has_the_line_of_the_key() throws Exception {
		assertError("local t\nreturn t\n  .\n  name", "t:4: attempt to index a nil value");
		assertError("local t = {}\nreturn t\n[\n'a'\n]\n.b", "t:6: attempt to index a nil value");
		assertError("local t = {}\nreturn t\n.\na\n.\nb", "t:6: attempt to index a nil value");
	}

	@Test
	public void test_unchanged_comparisons_and_unary_operators() throws Exception {
		assertError("local a = {}\nreturn a\n<\n{}", "t:4: attempt to compare two table values");
		assertError("return -\n{}", "t:1: attempt to perform arithmetic on a table value");
		assertError("a\n=\n-\n\nprint\n;", "t:3: attempt to perform arithmetic on a function value");
	}

}
