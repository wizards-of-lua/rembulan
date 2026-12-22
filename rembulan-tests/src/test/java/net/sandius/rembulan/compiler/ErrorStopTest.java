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

import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.Variable;
import net.sandius.rembulan.env.RuntimeEnvironments;
import net.sandius.rembulan.exec.CallException;
import net.sandius.rembulan.exec.CallPausedException;
import net.sandius.rembulan.exec.Continuation;
import net.sandius.rembulan.exec.DirectCallExecutor;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.lib.StandardLibrary;
import net.sandius.rembulan.runtime.DebugFrame;
import net.sandius.rembulan.runtime.DebugHooks;
import net.sandius.rembulan.runtime.HotReload;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.runtime.SchedulingContext;
import net.sandius.rembulan.testenv.TestBase;
import org.junit.After;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Code compiled with debug hooks stops at an error if the debugger wants it
 * ({@link SchedulingContext#errorHook(Throwable, boolean)}): at the start of the statement that
 * raised it, with the values of the local variables. Resumed there, the error goes on; after a
 * jump or a hot reload, the code goes on from its new place (issue #172).
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class ErrorStopTest extends TestBase {

	/** A debugger that stops at errors, and at breakpoints. */
	static class TestDebugger implements SchedulingContext {
		final Set<String> breakpoints = new HashSet<>();
		/** The errors the hook was called for: "[caught ]message". */
		final List<String> errors = new ArrayList<>();
		boolean stopAtUncaught = true;
		boolean stopAtCaught;
		private boolean pauseRequested;

		@Override
		public void registerTicks(int ticks) {
		}

		@Override
		public void lineHook(String chunkName, int line, int depth) {
			if (breakpoints.contains(chunkName + ":" + line)) {
				pauseRequested = true;
			}
		}

		@Override
		public boolean shouldPause() {
			boolean result = pauseRequested;
			pauseRequested = false;
			return result;
		}

		@Override
		public boolean errorHook(Throwable error, boolean caught) {
			errors.add((caught ? "caught " : "") + error.getMessage());
			return caught ? stopAtCaught : stopAtUncaught;
		}
	}

	private final List<String> chunks = new ArrayList<>();

	@After
	public void clearHooks() {
		for (String c : chunks) {
			DebugHooks.clearBreakpoints(c);
		}
	}

	private StateContext state;
	private Table env;
	private TestDebugger debugger;
	private DirectCallExecutor executor;
	private int versions;

	private LuaFunction compile(String chunkName, String program, CompilerSettings settings)
			throws Exception {
		chunks.add(chunkName);
		if (state == null) {
			state = StateContexts.newDefaultInstance();
			env = StandardLibrary.in(RuntimeEnvironments.system()).installInto(state);
			debugger = new TestDebugger();
			executor = DirectCallExecutor.newExecutor(() -> debugger);
		}
		versions += 1;
		return CompilerChunkLoader.of(settings,
				"ErrorStopTest_" + chunkName.replace('.', '_') + "_" + versions)
				.loadTextChunk(new Variable(env), chunkName, program);
	}

	private LuaFunction compile(String chunkName, String program) throws Exception {
		return compile(chunkName, program, CompilerSettings.defaultSettings().withDebugHooks(true));
	}

	private void breakAt(String chunkName, int line) {
		debugger.breakpoints.add(chunkName + ":" + line);
		DebugHooks.setBreakpoint(chunkName, line, true);
	}

	private Continuation runToPause(LuaFunction main) throws Exception {
		try {
			executor.call(state, main);
		}
		catch (CallPausedException ex) {
			return ex.getContinuation();
		}
		throw new AssertionError("didn't pause");
	}

	private Continuation resumeToPause(Continuation cont) throws Exception {
		try {
			executor.resume(cont);
		}
		catch (CallPausedException ex) {
			return ex.getContinuation();
		}
		throw new AssertionError("didn't pause");
	}

	/** The message of the error that ends the call when it is resumed. */
	private String resumeToError(Continuation cont) throws Exception {
		try {
			executor.resume(cont);
		}
		catch (CallException ex) {
			return ex.getCause().getMessage();
		}
		throw new AssertionError("didn't fail");
	}

	private static String lines(List<DebugFrame> frames) {
		StringBuilder sb = new StringBuilder();
		for (DebugFrame f : frames) {
			if (f.chunkName != null) {
				sb.append(sb.length() > 0 ? " " : "").append(f.line);
			}
		}
		return sb.toString();
	}

	private static final String INDEX = String.join("\n", //
			"local function f(t)", //  1
			"  local x = 1", //        2
			"  return t.a.b + x", //   3
			"end", //                  4
			"local r = f({})", //      5
			"return r"); //            6

	@Test
	public void test_a_an_uncaught_error_stops_at_its_statement_with_the_locals() throws Exception {
		LuaFunction main = compile("index.lua", INDEX);
		Continuation cont = runToPause(main);
		List<DebugFrame> frames = DebugFrame.of(cont);
		assertThat(lines(frames)).isEqualTo("3 5");
		assertThat(frames.get(0).locals.get("x")).isEqualTo(1L);
		assertThat(frames.get(0).locals.get("t")).isInstanceOf(Table.class);
		assertThat(debugger.errors.size()).isEqualTo(1);
		assertThat(debugger.errors.get(0)).contains("attempt to index a nil value");
		assertThat(DebugFrame.stoppedError(cont).getMessage())
				.contains("attempt to index a nil value");
	}

	@Test
	public void test_b_resumed_there_the_error_goes_on_and_stops_no_more() throws Exception {
		LuaFunction main = compile("index.lua", INDEX);
		Continuation cont = runToPause(main);
		assertThat(resumeToError(cont)).contains("attempt to index a nil value");
		assertThat(debugger.errors.size()).isEqualTo(1);
	}

	@Test
	public void test_c_a_jump_to_the_statement_runs_it_again() throws Exception {
		LuaFunction main = compile("index.lua", INDEX);
		Continuation cont = runToPause(main);
		Table t = (Table) DebugFrame.of(cont).get(0).locals.get("t");
		Table a = state.newTable();
		a.rawset("b", 41L);
		t.rawset("a", a);
		assertThat(HotReload.jump(cont, 3, 0)).isTrue();
		assertThat(DebugFrame.stoppedError(cont)).isNull();
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 42L });
	}

	private static final String PCALL = String.join("\n", //
			"local ok, e = pcall(function()", //  1
			"  local a = 1", //                   2
			"  error('boom ' .. a)", //           3
			"end)", //                            4
			"return ok, e"); //                   5

	@Test
	public void test_d_an_error_that_pcall_catches_doesnt_stop() throws Exception {
		LuaFunction main = compile("pcall.lua", PCALL);
		Object[] result = executor.call(state, main);
		assertThat(result[0]).isEqualTo(Boolean.FALSE);
		assertThat(String.valueOf(result[1])).contains("boom 1");
		assertThat(debugger.errors.size()).isEqualTo(1);
		assertThat(debugger.errors.get(0)).startsWith("caught ");
	}

	@Test
	public void test_e_a_pcall_that_waits_after_a_pause_still_catches() throws Exception {
		LuaFunction main = compile("pcall.lua", PCALL);
		breakAt("pcall.lua", 2);
		Continuation cont = runToPause(main);
		debugger.breakpoints.clear();
		Object[] result = executor.resume(cont);
		assertThat(result[0]).isEqualTo(Boolean.FALSE);
		assertThat(debugger.errors.size()).isEqualTo(1);
		assertThat(debugger.errors.get(0)).startsWith("caught ");
	}

	@Test
	public void test_f_stopping_at_caught_errors_too() throws Exception {
		LuaFunction main = compile("pcall.lua", PCALL);
		debugger.stopAtCaught = true;
		Continuation cont = runToPause(main);
		List<DebugFrame> frames = DebugFrame.of(cont);
		assertThat(lines(frames)).isEqualTo("3 1");
		assertThat(frames.get(0).locals.get("a")).isEqualTo(1L);
		Object[] result = executor.resume(cont);
		assertThat(result[0]).isEqualTo(Boolean.FALSE);
		assertThat(String.valueOf(result[1])).contains("boom 1");
		assertThat(debugger.errors.size()).isEqualTo(1);
	}

	private static final String COROUTINES = String.join("\n", //
			"local co = coroutine.create(function()", //  1
			"  error('in co')", //                        2
			"end)", //                                    3
			"local ok = coroutine.resume(co)", //         4
			"local w = coroutine.wrap(function()", //     5
			"  local b = 2", //                           6
			"  error('in wrap ' .. b)", //                7
			"end)", //                                    8
			"w()", //                                     9
			"return ok"); //                              10

	@Test
	public void test_g_coroutine_resume_catches_errors_coroutine_wrap_doesnt() throws Exception {
		LuaFunction main = compile("co.lua", COROUTINES);
		Continuation cont = runToPause(main);
		DebugFrame top = DebugFrame.of(cont).get(0);
		assertThat(top.line).isEqualTo(7);
		assertThat(top.locals.get("b")).isEqualTo(2L);
		assertThat(debugger.errors.size()).isEqualTo(2);
		assertThat(debugger.errors.get(0)).startsWith("caught ").contains("in co");
		assertThat(debugger.errors.get(1)).contains("in wrap 2");
		// on: the error leaves the coroutine and the main chunk, without another stop
		assertThat(resumeToError(cont)).contains("in wrap 2");
		assertThat(debugger.errors.size()).isEqualTo(2);
	}

	private static final String AFTER_CALL = String.join("\n", //
			"local function g()", //    1
			"  return nil", //          2
			"end", //                   3
			"local v = g().x", //       4
			"return v"); //             5

	@Test
	public void test_h_an_error_in_a_statement_that_was_paused_in_a_call() throws Exception {
		LuaFunction main = compile("after.lua", AFTER_CALL);
		breakAt("after.lua", 2);
		Continuation cont = runToPause(main);
		assertThat(lines(DebugFrame.of(cont))).isEqualTo("2 4");
		cont = resumeToPause(cont);
		assertThat(lines(DebugFrame.of(cont))).isEqualTo("4");
		assertThat(debugger.errors.size()).isEqualTo(1);
	}

	@Test
	public void test_i_no_hook_without_debug_hooks() throws Exception {
		LuaFunction main = compile("plain.lua", INDEX, CompilerSettings.defaultSettings());
		try {
			executor.call(state, main);
			throw new AssertionError("didn't fail");
		}
		catch (CallException ex) {
			assertThat(ex.getCause().getMessage()).contains("attempt to index a nil value");
		}
		assertThat(debugger.errors.size()).isEqualTo(0);
	}

	private static final String LOOP = String.join("\n", //
			"local n = 0", //                   1
			"for k, v in pairs(nil) do", //     2
			"  n = n + 1", //                   3
			"end", //                           4
			"return n"); //                     5

	@Test
	public void test_j_an_error_in_a_loop_head() throws Exception {
		LuaFunction main = compile("loop.lua", LOOP);
		Continuation cont = runToPause(main);
		DebugFrame top = DebugFrame.of(cont).get(0);
		assertThat(top.line).isEqualTo(2);
		assertThat(top.locals.get("n")).isEqualTo(0L);
	}

	@Test
	public void test_k_a_large_function_split_into_segments() throws Exception {
		StringBuilder program = new StringBuilder();
		program.append("local t = 0\n");
		for (int i = 1; i <= 40; i++) {
			program.append(i == 30 ? "t = t + nil\n" : "t = t + " + i + "\n");
		}
		program.append("return t\n");
		LuaFunction main = compile("large.lua", program.toString(),
				CompilerSettings.defaultSettings().withDebugHooks(true).withNodeSizeLimit(20));
		Continuation cont = runToPause(main);
		DebugFrame top = DebugFrame.of(cont).get(0);
		assertThat(top.line).isEqualTo(31);
		assertThat(top.locals.get("t")).isEqualTo(435L);  // 1 + ... + 29
	}

	@Test
	public void test_l_after_a_hot_reload_the_statement_runs_again_in_the_new_code()
			throws Exception {
		LuaFunction main = compile("index.lua", INDEX);
		Continuation cont = runToPause(main);
		HotReloadTest.Edited edited = new HotReloadTest.Edited(INDEX,
				HotReloadTest.replace(INDEX, "t.a.b + x", "(t.a and t.a.b or 41) + x"));
		LuaFunction next = compile("index.lua", edited.newText);
		HotReload.swap(main.getClass(), next.getClass(), edited);
		assertThat(HotReload.rebuild(cont)).isTrue();
		assertThat(DebugFrame.stoppedError(cont)).isNull();
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 42L });
		assertThat(debugger.errors.size()).isEqualTo(1);
	}

	@Test
	public void test_m_a_hot_reload_of_other_code_keeps_the_error() throws Exception {
		LuaFunction main = compile("index.lua", INDEX);
		Continuation cont = runToPause(main);
		String other = "return function() return 1 end";
		LuaFunction before = compile("other.lua", other);
		HotReloadTest.Edited edited = new HotReloadTest.Edited(other,
				HotReloadTest.replace(other, "return 1", "return 2"));
		LuaFunction next = compile("other.lua", edited.newText);
		HotReload.swap(before.getClass(), next.getClass(), edited);
		assertThat(HotReload.rebuild(cont)).isFalse();
		assertThat(DebugFrame.stoppedError(cont)).isNotNull();
		assertThat(resumeToError(cont)).contains("attempt to index a nil value");
		assertThat(debugger.errors.size()).isEqualTo(1);
	}

}
