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

import net.sandius.rembulan.ByteString;
import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.Variable;
import net.sandius.rembulan.env.RuntimeEnvironments;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.lib.StandardLibrary;
import net.sandius.rembulan.load.ChunkLoader;
import net.sandius.rembulan.parser.ParseException;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * As in PUC-Lua, {@code load} gives nil and a message for code nested too deeply, and compiles a
 * long chain of operators, calls or indexing, which is no nesting (issue #119). The expected
 * messages are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class LuaCompiler_NestingTest extends TestBase {

	/** Runs the program with a standard library that has a chunk loader, so that load exists. */
	private static Object[] runWithLoad(String program) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		ChunkLoader loader = CompilerChunkLoader.of(compilerSettings(), "NestingTest");
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).withLoader(loader)
				.installInto(state);
		LuaFunction main = loader.loadTextChunk(new Variable(env), "test", program);
		return call(state, main);
	}

	/**
	 * Runs the program as {@link #runWithLoad} does, on a thread with a small stack (256 KB): on it,
	 * compiling a chain of 5000 links overflows the stack, so the compiler compiles it again on a
	 * thread of its own.
	 */
	private static Object[] runWithLoadOnSmallStack(String program) throws Exception {
		Object[][] result = new Object[1][];
		Throwable[] failure = new Throwable[1];
		Thread thread = new Thread(null, () -> {
			try {
				result[0] = runWithLoad(program);
			}
			catch (Throwable ex) {
				failure[0] = ex;
			}
		}, "small stack", 256 * 1024);
		thread.start();
		thread.join();
		if (failure[0] instanceof Exception) {
			throw (Exception) failure[0];
		}
		else if (failure[0] instanceof Error) {
			throw (Error) failure[0];
		}
		return result[0];
	}

	/** The results of {@code load} for the source that the Lua expression {@code source} gives. */
	private static Object[] load(String source) throws Exception {
		return runWithLoad("local f, msg = load(" + source + ") return f ~= nil, msg");
	}

	private static void assertLoadError(String source, String expectedMessage) throws Exception {
		Object[] actual = load(source);
		assertThat(actual[0]).as(source).isEqualTo(false);
		assertThat(String.valueOf(actual[1])).as(source).isEqualTo(expectedMessage);
	}

	@Test(timeout = 60000)
	public void test_code_nested_too_deeply_is_a_load_error() throws Exception {
		assertLoadError("'return ' .. string.rep('(', 5000) .. '1' .. string.rep(')', 5000)",
				"[string \"return ((((((((((((((((((((((((((((((((((((((...\"]:1:"
						+ " too many C levels (limit is 200) in main function near '('");
		assertLoadError("'return ' .. string.rep('- ', 300) .. '1'",
				"[string \"return - - - - - - - - - - - - - - - - - - - ...\"]:1:"
						+ " too many C levels (limit is 200) in main function near '-'");
		assertLoadError("'return ' .. string.rep(\"'a' .. \", 300) .. \"'a'\"",
				"[string \"return 'a' .. 'a' .. 'a' .. 'a' .. 'a' .. 'a'...\"]:1:"
						+ " too many C levels (limit is 200) in main function near ''a''");
		assertLoadError("string.rep('do ', 300) .. string.rep('end ', 300)",
				"[string \"do do do do do do do do do do do do do do do ...\"]:1:"
						+ " too many C levels (limit is 200) in main function near 'do'");
		assertLoadError("'local t = {} ' .. string.rep('t.a, ', 300) .. 't.a = 1'",
				"[string \"local t = {} t.a, t.a, t.a, t.a, t.a, t.a, t....\"]:1:"
						+ " too many C levels (limit is 200) in main function near ','");
	}

	@Test(timeout = 60000)
	public void test_the_message_names_the_function_nested_too_deeply() throws Exception {
		assertLoadError("'local x = 1\\nlocal function f()\\n  return ' .. string.rep('(', 300) .. '1'"
						+ " .. string.rep(')', 300) .. '\\nend'",
				"[string \"local x = 1...\"]:3:"
						+ " too many C levels (limit is 200) in function at line 2 near '('");
		assertLoadError("string.rep('return function() ', 150) .. string.rep('end ', 150)",
				"[string \"return function() return function() return fu...\"]:1:"
						+ " too many C levels (limit is 200) in function at line 1 near 'return'");
	}

	@Test(timeout = 60000)
	public void test_code_nested_up_to_the_limit_compiles() throws Exception {
		// a statement, an expression and 198 parentheses: 200 levels
		// (PUC-Lua: 196 parentheses, as it counts the C calls it parses in too)
		assertThat(load("'return ' .. string.rep('(', 198) .. '1' .. string.rep(')', 198)")[0])
				.isEqualTo(true);
		assertThat(load("'return ' .. string.rep('(', 199) .. '1' .. string.rep(')', 199)")[0])
				.isEqualTo(false);
		assertThat(load("string.rep('do ', 200) .. string.rep('end ', 200)")[0]).isEqualTo(true);
		assertThat(load("string.rep('do ', 201) .. string.rep('end ', 201)")[0]).isEqualTo(false);
	}

	@Test(timeout = 60000)
	public void test_long_chains_compile() throws Exception {
		Object[] actual = runWithLoadOnSmallStack(String.join("\n",
				"local n = 5000",
				"local sum = load('return ' .. string.rep('1 + ', n) .. '1')()",
				"local less = load('return ' .. string.rep('1 < ', n) .. '1') ~= nil",
				"local calls = load('local function f() return f end return f' .. string.rep('()', n))",
				"local fields = load('local t = {} t.a = t return t' .. string.rep('.a', n))",
				"return sum, less, type(calls()), type(fields())"));

		assertThat(actual).containsExactly(5001L, true, "function", "table");
	}

	@Test(timeout = 60000)
	public void test_a_chain_too_long_for_the_compiler_thread_is_a_parse_error() throws Exception {
		StringBuilder source = new StringBuilder("return ");
		for (int i = 0; i < 50000; i++) {
			source.append("1 + ");
		}
		source.append("1");

		ParseException error = null;
		try {
			new LuaCompiler(compilerSettings())
					.compileOnNewThread(ByteString.of(source.toString()), "chain", "Chain", 1024 * 1024);
		}
		catch (ParseException ex) {
			error = ex;
		}

		assertThat(error).isNotNull();
		assertThat(error.getMessage()).isEqualTo("chunk has too many syntax levels");
	}

}
