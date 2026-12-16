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
import net.sandius.rembulan.runtime.AbstractFunction0;
import net.sandius.rembulan.runtime.ExecutionContext;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.runtime.ResolvedControlThrowable;
import net.sandius.rembulan.runtime.UnresolvedControlThrowable;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code debug.getinfo} (issue #98) gives the fields of the options {@code S}, {@code l},
 * {@code u} and {@code f} as PUC-Lua 5.3.6 does, for a function and for a level of the call
 * stack, also after a pause. The expected values are PUC-Lua's, but for a function that calls
 * {@code getinfo} by a tail call: it has returned in Rembulan.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class DebugLib_GetInfoTest {

	/** A function that pauses the call unconditionally, as a host's scheduler may. */
	static class Pause extends AbstractFunction0 {
		@Override
		public void invoke(ExecutionContext context) throws ResolvedControlThrowable {
			try {
				context.pause();
			}
			catch (UnresolvedControlThrowable ct) {
				throw ct.resolve(this, null);
			}
			resume(context, null);
		}

		@Override
		public void resume(ExecutionContext context, Object suspendedState) {
			context.getReturnBuffer().setTo();
		}
	}

	/** Runs the program, resuming it after each pause, and returns its results. */
	static Object[] run(String chunkName, String program) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).withDebug(true).installInto(state);
		env.rawset("pause", new Pause());
		LuaFunction main = CompilerChunkLoader.of("DebugLibTest")
				.loadTextChunk(new Variable(env), chunkName, program);
		DirectCallExecutor executor = DirectCallExecutor.newExecutor();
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

	private static Object[] run(String program) throws Exception {
		return run("getinfo.lua", program);
	}

	@Test
	public void test_level() throws Exception {
		String program = "local function f()\n"
				+ "  local i = debug.getinfo(1, 'Sl')\n"
				+ "  return i\n"
				+ "end\n"
				+ "local i = f()\n"
				+ "return i.source, i.short_src, i.what, i.linedefined, i.lastlinedefined, i.currentline";
		assertThat(run(program)).isEqualTo(new Object[] { "=getinfo.lua", "getinfo.lua", "Lua", 1L, 4L, 2L });
	}

	@Test
	public void test_level_of_a_caller() throws Exception {
		String program = "local function f()\n"
				+ "  local i = debug.getinfo(2, 'lf')\n"
				+ "  return i\n"
				+ "end\n"
				+ "local function g()\n"
				+ "  local i = f()\n"
				+ "  return i\n"
				+ "end\n"
				+ "local i = g()\n"
				+ "return i.currentline, i.func == g";
		assertThat(run(program)).isEqualTo(new Object[] { 6L, true });
	}

	@Test
	public void test_level_after_a_pause() throws Exception {
		String program = "local function f()\n"
				+ "  pause()\n"
				+ "  local i = debug.getinfo(2, 'l')\n"
				+ "  return i\n"
				+ "end\n"
				+ "local i = f()\n"
				+ "return i.currentline";
		assertThat(run(program)).isEqualTo(new Object[] { 6L });
	}

	@Test
	public void test_main_chunk() throws Exception {
		String program = "local i = debug.getinfo(1)\n"
				+ "return i.what, i.linedefined, i.lastlinedefined, i.nparams, i.isvararg, i.currentline";
		assertThat(run(program)).isEqualTo(new Object[] { "main", 0L, 0L, 0L, true, 1L });
	}

	@Test
	public void test_function() throws Exception {
		String program = "local up = 1\n"
				+ "local function g(a, b, ...)\n"
				+ "  return up\n"
				+ "end\n"
				+ "local i = debug.getinfo(g)\n"
				+ "return i.what, i.linedefined, i.lastlinedefined, i.currentline, i.nups, i.nparams,\n"
				+ "    i.isvararg, i.func == g";
		assertThat(run(program)).isEqualTo(new Object[] { "Lua", 2L, 4L, -1L, 1L, 2L, true, true });
	}

	@Test
	public void test_method() throws Exception {
		String program = "local obj = {}\n"
				+ "function obj:m(a) end\n"
				+ "local i = debug.getinfo(obj.m, 'u')\n"
				+ "return i.nparams, i.isvararg";
		assertThat(run(program)).isEqualTo(new Object[] { 2L, false });
	}

	@Test
	public void test_java_function() throws Exception {
		String program = "local i = debug.getinfo(print)\n"
				+ "return i.source, i.short_src, i.what, i.linedefined, i.currentline, i.nups, i.nparams,\n"
				+ "    i.isvararg";
		assertThat(run(program)).isEqualTo(new Object[] { "=[C]", "[C]", "C", -1L, -1L, 0L, 0L, true });
	}

	@Test
	public void test_level_out_of_range() throws Exception {
		String program = "return debug.getinfo(100), debug.getinfo(-1), debug.getinfo(0, 'S').what";
		assertThat(run(program)).isEqualTo(new Object[] { null, null, "C" });
	}

	@Test
	public void test_invalid_option() throws Exception {
		String program = "return pcall(debug.getinfo, 1, 'Sx')";
		assertThat(run(program)).isEqualTo(new Object[] { false, "bad argument #2 to 'getinfo' (invalid option)" });
	}

	@Test
	public void test_suspended_coroutine() throws Exception {
		String program = "local co = coroutine.create(function()\n"
				+ "  coroutine.yield()\n"
				+ "end)\n"
				+ "coroutine.resume(co)\n"
				+ "return debug.getinfo(co, 0, 'S').what, debug.getinfo(co, 1, 'l').currentline,\n"
				+ "    debug.getinfo(co, 2)";
		assertThat(run(program)).isEqualTo(new Object[] { "C", 2L, null });
	}

	@Test
	public void test_in_a_message_handler() throws Exception {
		String program = "local function f()\n"
				+ "  error('x')\n"
				+ "end\n"
				+ "local _, i = xpcall(f, function()\n"
				+ "  return debug.getinfo(3, 'Sl')\n"
				+ "end)\n"
				+ "return i.short_src, i.currentline, i.linedefined";
		// level 1 is the handler, which made a tail call; 2 is error
		assertThat(run(program)).isEqualTo(new Object[] { "getinfo.lua", 2L, 1L });
	}

	@Test
	public void test_tail_call() throws Exception {
		String program = "local function f()\n"
				+ "  return debug.getinfo(1, 'S')\n"
				+ "end\n"
				+ "local i = f()\n"
				+ "return i.what, i.short_src";
		// PUC-Lua: "Lua", "getinfo.lua" (f), since it runs a C function before its caller returns
		assertThat(run(program)).isEqualTo(new Object[] { "tail", "(tail call)" });
	}

}
