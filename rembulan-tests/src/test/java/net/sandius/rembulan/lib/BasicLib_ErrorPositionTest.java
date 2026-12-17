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
 * The messages of {@code next} and of {@code load}'s reader function have a position in front
 * as in Lua 5.3 (issue #162): "invalid key to 'next'" is an error of the table, without one;
 * "reader function must return a string" has the position of the caller of {@code load}. The
 * expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class BasicLib_ErrorPositionTest extends TestBase {

	private Object[] runWithLoad(String program) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		ChunkLoader loader = CompilerChunkLoader.of(compilerSettings(), "ErrorPositionTest");
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).withLoader(loader)
				.installInto(state);
		LuaFunction main = loader.loadTextChunk(new Variable(env), "test", program);
		return call(state, main);
	}

	@Test
	public void test_invalid_key_to_next() throws Exception {
		Object[] actual = run("local function e(f) return select(2, pcall(f)) end\n"
				+ "return e(function() return next({}, 'x') end),\n"
				+ "  e(function() for k in next, {a = 1}, 'b' do end end)");
		assertThat(actual).containsExactly("invalid key to 'next'", "invalid key to 'next'");
	}

	@Test
	public void test_reader_function_must_return_a_string() throws Exception {
		// a reader written in Java: a Lua reader could be paused, and after a resume the
		// position of the caller is not known
		Object[] actual = runWithLoad("local f, e = load(coroutine.isyieldable)\n"
				+ "local _, _, d = pcall(load, coroutine.isyieldable)\n"
				+ "return f, e, d");
		assertThat(actual).containsExactly(null, "test:1: reader function must return a string",
				"reader function must return a string");
	}

}
