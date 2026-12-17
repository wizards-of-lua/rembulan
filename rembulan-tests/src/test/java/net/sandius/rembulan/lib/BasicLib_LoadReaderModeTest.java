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

/**
 * {@code load} with a reader function checks the mode on the first character the reader
 * returns, before it calls the reader again (issue #155). The expected values are PUC-Lua
 * 5.3.6's (but for a reader that yields, which Lua doesn't allow).
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class BasicLib_LoadReaderModeTest extends TestBase {

	private Object[] runWithLoad(String program) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		ChunkLoader loader = CompilerChunkLoader.of(compilerSettings(), "LoadReaderModeTest");
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).withLoader(loader)
				.installInto(state);
		LuaFunction main = loader.loadTextChunk(new Variable(env), "test", program);
		return call(state, main);
	}

	/** A reader that counts its calls in {@code n} and returns three pieces of {@code s}. */
	private static final String READER = "local n = 0\n"
			+ "local function reader(s)\n"
			+ "  n = 0\n"
			+ "  return function() n = n + 1; if n <= 3 then return s end end\n"
			+ "end\n";

	@Test
	public void test_a_text_chunk_with_mode_b() throws Exception {
		Object[] actual = runWithLoad(READER + "local f, e = load(reader('x = 1 '), '=c', 'b')\n"
				+ "return f, e, n");
		assertThat(actual).containsExactly(null, "attempt to load a text chunk (mode is 'b')", 1L);
	}

	@Test
	public void test_a_binary_chunk_with_mode_t() throws Exception {
		Object[] actual = runWithLoad(READER + "local f, e = load(reader('\\27Lua'), '=c', 't')\n"
				+ "return f, e, n");
		assertThat(actual).containsExactly(null, "attempt to load a binary chunk (mode is 't')", 1L);
	}

	@Test
	public void test_an_empty_chunk_with_mode_b() throws Exception {
		Object[] actual = runWithLoad(READER + "local f, e = load(reader(''), '=c', 'b')\n"
				+ "return f, e, n");
		assertThat(actual).containsExactly(null, "attempt to load a text chunk (mode is 'b')", 1L);
	}

	@Test
	public void test_a_chunk_that_fits_the_mode_is_read_to_its_end() throws Exception {
		Object[] actual = runWithLoad(READER + "local f = load(reader('x = 1 '), '=c', 't')\n"
				+ "return type(f), n");
		assertThat(actual).containsExactly("function", 4L);
	}

	@Test
	public void test_the_mode_is_checked_after_the_reader_yields() throws Exception {
		Object[] actual = runWithLoad(READER + "local r = reader('x = 1 ')\n"
				+ "local co = coroutine.wrap(function()\n"
				+ "  return load(function() coroutine.yield(); return r() end, '=c', 'b')\n"
				+ "end)\n"
				+ "co()\n"
				+ "local f, e = co()\n"
				+ "return f, e, n");
		assertThat(actual).containsExactly(null, "attempt to load a text chunk (mode is 'b')", 1L);
	}

}
