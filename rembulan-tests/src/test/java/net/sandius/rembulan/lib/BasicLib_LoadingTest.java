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
import net.sandius.rembulan.exec.DirectCallExecutor;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.load.ChunkLoader;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * load, loadfile, dofile and package.searchpath as in Lua 5.3 (issue #95): the first line of
 * a file with {@code #} and a byte order mark, the modes, an error of a reader function, empty
 * templates. The expected values are PUC-Lua 5.3.6's (but for a reader that pauses, which
 * Lua doesn't allow).
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class BasicLib_LoadingTest extends TestBase {

	/** Runs the program with a loader: {@code load}, {@code loadfile} and {@code dofile} need it. */
	private Object[] runWithLoad(String program, Object... args) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		ChunkLoader loader = CompilerChunkLoader.of("LoadingTest");
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).withLoader(loader)
				.installInto(state);
		LuaFunction main = loader.loadTextChunk(new Variable(env), "test", program);
		return DirectCallExecutor.newExecutor().call(state, main, args);
	}

	private Path file(String prefix, String text) throws Exception {
		byte[] p = prefix.getBytes(StandardCharsets.ISO_8859_1);
		byte[] t = text.getBytes(StandardCharsets.ISO_8859_1);
		byte[] bytes = new byte[p.length + t.length];
		System.arraycopy(p, 0, bytes, 0, p.length);
		System.arraycopy(t, 0, bytes, p.length, t.length);
		return createTempBinaryFile(bytes);
	}

	private static final String BOM = "\u00ef\u00bb\u00bf";

	@Test
	public void test_files_without_a_first_line_with_hash_and_a_byte_order_mark() throws Exception {
		Path shebang = file("", "#!/usr/bin/lua\nreturn 7\n");
		Path both = file(BOM, "# a comment\nlocal x = 1\nerror('at3')\n");
		Path bom = file(BOM, "return 8\n");
		Object[] actual = runWithLoad("local a, b, c = ...\n"
				+ "return loadfile(a)(), select(2, pcall(dofile, b)):match(':(%d+): at3$'), dofile(c)",
				shebang.toString(), both.toString(), bom.toString());
		assertThat(actual).containsExactly(7L, "3", 8L);
	}

	@Test
	public void test_loadfile_returns_the_error_of_a_mode() throws Exception {
		Path shebang = file("", "#!/usr/bin/lua\nreturn 7\n");
		Object[] actual = runWithLoad("return pcall(loadfile, ..., 'b')", shebang.toString());
		assertThat(actual).containsExactly(true, null, "attempt to load a text chunk (mode is 'b')");
	}

	@Test
	public void test_load_checks_the_mode_against_the_kind_of_chunk() throws Exception {
		Object[] actual = runWithLoad("local a, b = load('\\27Lua', 'x', 't')\n"
				+ "local c, d = load('return 1', 'x', 'b')\n"
				+ "local e, f = load(function() return nil end, '=r', 'b')\n"
				+ "return a, b, c, d, e, f");
		assertThat(actual).containsExactly(null, "attempt to load a binary chunk (mode is 't')",
				null, "attempt to load a text chunk (mode is 'b')",
				null, "attempt to load a text chunk (mode is 'b')");
	}

	@Test
	public void test_load_returns_an_error_of_the_reader() throws Exception {
		Object[] actual = runWithLoad("local a, b = load(function() error('hhi', 0) end)\n"
				+ "local n, t = 0, {}\n"
				+ "local c, d = load(function() n = n + 1; if n == 1 then return 'return ' end; error(t) end)\n"
				+ "return a, b, c, d == t");
		assertThat(actual).containsExactly(null, "hhi", null, true);
	}

	@Test
	public void test_load_returns_an_error_of_the_reader_after_a_pause() throws Exception {
		Object[] actual = runWithLoad("local co = coroutine.wrap(function()\n"
				+ "  return load(function() coroutine.yield('paused'); error('after', 0) end)\n"
				+ "end)\n"
				+ "local p = co()\n"
				+ "return p, co()");
		assertThat(actual).containsExactly("paused", null, "after");
	}

	@Test
	public void test_searchpath_skips_empty_templates() throws Exception {
		Object[] actual = runWithLoad("local a, b = package.searchpath('x', '/no/?;;')\n"
				+ "local c, d = package.searchpath('x', ';;/no/?;')\n"
				+ "return a, b, c, d");
		assertThat(actual).containsExactly(null, "\n\tno file '/no/x'", null, "\n\tno file '/no/x'");
	}

}
