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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Chunk names are shortened as Lua 5.3's {@code luaO_chunkid} does it, counted in bytes and up
 * to the first zero byte, and so are the file names of {@code loadfile}, {@code dofile} and
 * {@code require} (issue #163). The expected values are PUC-Lua 5.3.6's, as Java decodes its
 * messages: a name cut within a UTF-8 character ends in U+FFFD.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class BasicLib_ChunkIdTest extends TestBase {

	private Object[] runWithLoad(String program, Object... args) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		ChunkLoader loader = CompilerChunkLoader.of(compilerSettings(), "ChunkIdTest");
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).withLoader(loader)
				.installInto(state);
		LuaFunction main = loader.loadTextChunk(new Variable(env), "test", program);
		return call(state, main, args);
	}

	/** The message of the error of the chunk {@code error('x')}, loaded with the given name. */
	private static final String MESSAGE = "local function message(...)\n"
			+ "  return select(2, pcall(load(\"error('x')\", ...)))\n"
			+ "end\n";

	private static String repeat(String s, int n) {
		StringBuilder bld = new StringBuilder();
		for (int i = 0; i < n; i++) {
			bld.append(s);
		}
		return bld.toString();
	}

	private static final String E = "\u00e9";

	@Test
	public void test_names_are_shortened_by_bytes() throws Exception {
		Object[] actual = runWithLoad(MESSAGE + "local e = '\\195\\169'\n"
				+ "return message('=' .. e:rep(40)), message('@' .. e:rep(40)), message(e:rep(30))");
		assertThat(actual).containsExactly(repeat(E, 29) + "\ufffd:1: x", "..." + repeat(E, 28) + ":1: x",
				"[string \"" + repeat(E, 22) + "\ufffd...\"]:1: x");
	}

	@Test
	public void test_names_end_at_a_zero_byte() throws Exception {
		Object[] actual = runWithLoad(MESSAGE
				+ "return message('=ab\\0cd'), message('@ab\\0cd'), message('ab\\0cd'), message('a\\0b\\nc')");
		assertThat(actual).containsExactly("ab:1: x", "ab:1: x", "[string \"ab\"]:1: x", "[string \"a\"]:1: x");
	}

	@Test
	public void test_file_names_are_shortened() throws Exception {
		Path dir = Paths.get("temp", "a_directory_with_a_long_name_to_exceed_the_chunk_id_limit");
		Files.createDirectories(dir);
		Files.write(dir.resolve("mod.lua"), "error('x')".getBytes(StandardCharsets.UTF_8));
		Files.write(dir.resolve("bad.lua"), "x = = 1".getBytes(StandardCharsets.UTF_8));
		Files.write(Paths.get("temp", "short.lua"), "error('x')".getBytes(StandardCharsets.UTF_8));

		Object[] actual = runWithLoad("local dir = ...\n"
				+ "local a = select(2, pcall(dofile, dir .. '/mod.lua'))\n"
				+ "local b = select(2, loadfile(dir .. '/bad.lua')):match('^(.-):%d+:')\n"
				+ "package.path = dir .. '/?.lua'\n"
				+ "local c = select(2, pcall(require, 'mod'))\n"
				+ "local d = select(2, pcall(dofile, 'temp/short.lua'))\n"
				+ "return a, b, c, d",
				dir.toString().replace('\\', '/'));

		String tail = "...ry_with_a_long_name_to_exceed_the_chunk_id_limit/";
		assertThat(actual).containsExactly(tail + "mod.lua:1: x", tail + "bad.lua", tail + "mod.lua:1: x",
				"temp/short.lua:1: x");
	}

}
