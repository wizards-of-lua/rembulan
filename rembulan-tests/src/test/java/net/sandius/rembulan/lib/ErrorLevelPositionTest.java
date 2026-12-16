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
import net.sandius.rembulan.exec.CallPausedException;
import net.sandius.rembulan.exec.Continuation;
import net.sandius.rembulan.exec.DirectCallExecutor;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.load.ChunkLoader;
import net.sandius.rembulan.runtime.LuaFunction;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code error} with a string at level 2 and higher has the position of the function at that
 * level in front of the message, as in Lua 5.3 (issue #136), also when the call was paused.
 * The expected messages are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class ErrorLevelPositionTest {

	private static final String CHECK_AT_LEVEL_3 =
			"local function check(v) if not v then error('v expected', 3) end end\n"
			+ "local function f(v) check(v) end\n"
			+ "local function g()\n"
			+ "  f(nil)\n"
			+ "end\n"
			+ "g()";

	/**
	 * Runs {@code program} as chunk "t" in pcall, resuming it after each pause of the tick limit,
	 * and returns the results of pcall.
	 */
	private static Object[] pcall(String program, long tickLimit) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		ChunkLoader loader = CompilerChunkLoader.of("ErrorLevelPositionTest");
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).withLoader(loader)
				.installInto(state);
		env.rawset("program", loader.loadTextChunk(new Variable(env), "t", program));
		LuaFunction main = loader.loadTextChunk(new Variable(env), "main", "return pcall(program)");
		DirectCallExecutor executor = DirectCallExecutor.newExecutorWithTickLimit(tickLimit);
		Continuation continuation = null;
		while (true) {
			try {
				return continuation == null ? executor.call(state, main) : executor.resume(continuation);
			}
			catch (CallPausedException ex) {
				continuation = ex.getContinuation();
			}
		}
	}

	private static Object[] pcall(String program) throws Exception {
		return pcall(program, Long.MAX_VALUE);
	}

	/** The error message of running {@code program} as chunk "t" in pcall. */
	private static Object errorOf(String program) throws Exception {
		Object[] result = pcall(program);
		assertThat(result[0]).as(program).isEqualTo(false);
		return result[1];
	}

	@Test
	public void test_level_2_and_3() throws Exception {
		assertThat(errorOf("local function check(v) if not v then error('v expected', 2) end end\n"
				+ "check(nil)")).isEqualTo("t:2: v expected");
		assertThat(errorOf(CHECK_AT_LEVEL_3)).isEqualTo("t:4: v expected");
	}

	/** A function written in Java, as pcall, has no position; a level beyond the calls neither. */
	@Test
	public void test_java_function_and_beyond_the_calls() throws Exception {
		assertThat(pcall("return pcall(function() error('x', 2) end)")).containsExactly(true, false, "x");
		assertThat(pcall("local ok, e = pcall(function() error('x', 3) end)\nreturn e"))
				.containsExactly(true, "t:1: x");
		assertThat(errorOf("error('x', 50)")).isEqualTo("x");
		assertThat(pcall("local co = coroutine.wrap(function() error('x', 2) end)\n"
				+ "local ok, e = pcall(co)\nreturn e")).containsExactly(true, "x");
	}

	@Test
	public void test_tail_calls() throws Exception {
		assertThat(errorOf("local function f() return error('x', 2) end\n"
				+ "local function g()\n  f()\nend\ng()")).isEqualTo("t:3: x");
		assertThat(errorOf("local function f() error('x', 2) end\n"
				+ "local function g() return f() end\ng()")).isEqualTo("t:3: x");
	}

	/** A metamethod is called by the code of the operation, as in PUC-Lua. */
	@Test
	public void test_metamethod() throws Exception {
		assertThat(errorOf("local t = setmetatable({}, {__index = function(t, k) error('no field ' .. k, 2) end})\n"
				+ "local x = t.a")).isEqualTo("t:2: no field a");
	}

	/** The function at the level waits for a call that was resumed. */
	@Test
	public void test_after_a_yield_and_a_pause() throws Exception {
		assertThat(pcall("local function check(v) if not v then error('v expected', 3) end end\n"
				+ "local function f() coroutine.yield(); check(nil) end\n"
				+ "local co = coroutine.wrap(function()\n  f()\nend)\n"
				+ "co()\nlocal ok, e = pcall(co)\nreturn e")).containsExactly(true, "t:4: v expected");
		assertThat(pcall(CHECK_AT_LEVEL_3, 1)).containsExactly(false, "t:4: v expected");
	}

	/** Not a string, or level 0: the error object as it is. */
	@Test
	public void test_no_position() throws Exception {
		assertThat(errorOf("local function f() error(42, 2) end\nf()")).isEqualTo(42L);
		assertThat(errorOf("local function f() error('x', 0) end\nf()")).isEqualTo("x");
	}

}
