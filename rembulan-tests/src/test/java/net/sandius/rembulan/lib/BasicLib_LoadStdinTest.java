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
import net.sandius.rembulan.env.RuntimeEnvironments;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.load.ChunkLoader;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * {@code loadfile} and {@code dofile} without a file name read the chunk from the standard input
 * of the runtime environment, named {@code =stdin} (issue #167). The expected values are PUC-Lua
 * 5.3.6's. Without a standard input, both raise or return an error that says so.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class BasicLib_LoadStdinTest extends TestBase {

	/** Runs the program with {@code stdin} as the standard input, or none if it is {@code null}. */
	private Object[] runWithStdin(String stdin, String program) throws Exception {
		InputStream in = stdin != null ? new ByteArrayInputStream(stdin.getBytes(StandardCharsets.ISO_8859_1)) : null;
		StateContext state = StateContexts.newDefaultInstance();
		ChunkLoader loader = CompilerChunkLoader.of(compilerSettings(), "LoadStdinTest");
		Table env = StandardLibrary.in(RuntimeEnvironments.system(in, System.out, System.err))
				.withLoader(loader).installInto(state);
		LuaFunction main = loader.loadTextChunk(new Variable(env), "test", program);
		return call(state, main);
	}

	@Test
	public void test_loadfile_reads_the_standard_input() throws Exception {
		Object[] actual = runWithStdin("local a = ...\nreturn 5, a, x", "local f, e = loadfile()\n"
				+ "return e, f(1)");
		assertThat(actual).containsExactly(null, 5L, 1L, null);
	}

	@Test
	public void test_dofile_reads_the_standard_input() throws Exception {
		Object[] actual = runWithStdin("return 5, 6", "return dofile()");
		assertThat(actual).containsExactly(5L, 6L);
	}

	@Test
	public void test_the_chunk_is_named_stdin() throws Exception {
		Object[] actual = runWithStdin("\nerror('x')", "return select(2, pcall(dofile))");
		assertThat(actual).containsExactly("stdin:2: x");
	}

	@Test
	public void test_mode_and_environment() throws Exception {
		assertThat(runWithStdin("return x", "return loadfile(nil, 'b')"))
				.containsExactly(null, "attempt to load a text chunk (mode is 'b')");
		assertThat(runWithStdin("return x", "return loadfile(nil, 't', {x = 3})()"))
				.containsExactly(3L);
	}

	@Test
	public void test_a_byte_order_mark_and_a_first_line_with_hash_are_skipped() throws Exception {
		Object[] actual = runWithStdin("\u00ef\u00bb\u00bf#!/usr/bin/lua\nreturn 7", "return dofile()");
		assertThat(actual).containsExactly(7L);
	}

	@Test
	public void test_without_a_standard_input() throws Exception {
		Object[] actual = runWithStdin(null, "local f, e = loadfile()\n"
				+ "return f, e, select(2, pcall(dofile))");
		assertThat(actual).containsExactly(null, "not supported: loadfile from stdin",
				"not supported: 'dofile' from stdin");
	}

}
