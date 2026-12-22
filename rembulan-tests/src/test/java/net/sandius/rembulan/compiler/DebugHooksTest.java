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
import net.sandius.rembulan.exec.CallPausedException;
import net.sandius.rembulan.exec.Continuation;
import net.sandius.rembulan.exec.DirectCallExecutor;
import net.sandius.rembulan.exec.InvalidContinuationException;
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
 * Code compiled with debug hooks: it stops at a breakpoint line, shows its call stack with lines
 * and local variables (each to the end of its scope), steps into, over and out of calls, and
 * goes on.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class DebugHooksTest extends TestBase {

	enum Mode {
		RUN, INTO, OVER, OUT
	}

	/** A debugger as a scheduling context: pauses at a breakpoint or after a step. */
	static class TestDebugger implements SchedulingContext {
		final Set<String> breakpoints = new HashSet<>();
		/** The line hooks called: "chunk:line@depth". */
		final List<String> hooks = new ArrayList<>();
		Mode mode = Mode.RUN;
		/** The depth of the last stop. */
		int depth;
		private boolean pauseRequested;

		@Override
		public void registerTicks(int ticks) {
		}

		@Override
		public void lineHook(String chunkName, int line, int depth) {
			hooks.add(chunkName + ":" + line + "@" + depth);
			boolean stop = breakpoints.contains(chunkName + ":" + line)
					|| mode == Mode.INTO
					|| mode == Mode.OVER && depth <= this.depth
					|| mode == Mode.OUT && depth < this.depth;
			if (stop) {
				pauseRequested = true;
				this.depth = depth;
				step(Mode.RUN);
			}
		}

		@Override
		public void afterCallHook(String chunkName, int line, int depth) {
			hooks.add("after " + chunkName + ":" + line + "@" + depth);
			// back out of the function the debugger stopped in
			boolean stop = mode != Mode.RUN && depth < this.depth;
			if (stop) {
				pauseRequested = true;
				this.depth = depth;
				step(Mode.RUN);
			}
		}

		void step(Mode mode) {
			this.mode = mode;
			DebugHooks.stepping = mode != Mode.RUN;
		}

		@Override
		public boolean shouldPause() {
			boolean result = pauseRequested;
			pauseRequested = false;
			return result;
		}
	}

	private final List<String> chunks = new ArrayList<>();

	@After
	public void clearHooks() {
		DebugHooks.stepping = false;
		for (String c : chunks) {
			DebugHooks.clearBreakpoints(c);
		}
	}

	private StateContext state;
	private TestDebugger debugger;
	private DirectCallExecutor executor;

	private LuaFunction compile(String chunkName, String program, CompilerSettings settings)
			throws Exception {
		chunks.add(chunkName);
		state = StateContexts.newDefaultInstance();
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).installInto(state);
		debugger = new TestDebugger();
		executor = DirectCallExecutor.newExecutor(() -> debugger);
		return CompilerChunkLoader.of(settings, "DebugHooksTest_" + chunkName.replace('.', '_'))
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

	private static String lines(List<DebugFrame> frames) {
		StringBuilder sb = new StringBuilder();
		for (DebugFrame f : frames) {
			if (f.chunkName != null) {
				sb.append(sb.length() > 0 ? " " : "").append(f.line);
			}
		}
		return sb.toString();
	}

	private static final String ADD = String.join("\n", //
			"local function add(a, b)", // 1
			"  local s = a + b", //        2
			"  return s * 1", //           3
			"end", //                      4
			"local total = 0", //          5
			"for i = 1, 3 do", //          6
			"  total = add(total, i)", //  7
			"end", //                      8
			"return total"); //            9

	@Test
	public void test_a_stop_at_a_breakpoint_show_the_stack_step_and_go_on() throws Exception {
		LuaFunction main = compile("add.lua", ADD);
		breakAt("add.lua", 3);

		// runs to the breakpoint in add, in the first round of the loop
		Continuation cont = runToPause(main);
		List<DebugFrame> frames = DebugFrame.of(cont);
		assertThat(frames.get(0).chunkName).isEqualTo("add.lua");
		assertThat(frames.get(0).line).isEqualTo(3);
		assertThat(frames.get(0).locals.get("s")).isEqualTo(1L);
		assertThat(frames.get(1).line).isEqualTo(7);
		assertThat(frames.get(1).locals.get("i")).isEqualTo(1L);
		assertThat(debugger.depth).isEqualTo(2);

		// one step: from line 3 back into the loop
		debugger.breakpoints.clear();
		DebugHooks.setBreakpoint("add.lua", 3, false);
		debugger.step(Mode.INTO);
		cont = resumeToPause(cont);
		assertThat(DebugFrame.of(cont).get(0).line).isIn(6, 7);

		// go on to the end: the result is right, and no hook was called after the step
		int hooksSoFar = debugger.hooks.size();
		Object[] result = executor.resume(cont);
		assertThat(result).isEqualTo(new Object[] { 6L });
		assertThat(debugger.hooks.size()).isEqualTo(hooksSoFar);
	}

	@Test
	public void test_b_without_debug_hooks_no_hook_is_called() throws Exception {
		LuaFunction main = compile("plain.lua", ADD, CompilerSettings.defaultSettings());
		breakAt("plain.lua", 3);
		Object[] result = executor.call(state, main);
		assertThat(result).isEqualTo(new Object[] { 6L });
		assertThat(debugger.hooks).isEmpty();
	}

	@Test
	public void test_c_locals_keep_their_value_to_the_end_of_their_scope() throws Exception {
		LuaFunction main = compile("scope.lua", String.join("\n", //
				"local a = 1", //       1
				"local b = a + 1", //   2
				"local c = b + 1", //   3
				"do", //                4
				"  local d = c + 1", // 5
				"end", //               6
				"local e = 5", //       7
				"return e")); //        8
		breakAt("scope.lua", 7);
		Continuation cont = runToPause(main);
		DebugFrame f = DebugFrame.of(cont).get(0);
		assertThat(f.line).isEqualTo(7);
		// a, b and c aren't used any more, d is out of scope, e not yet declared
		assertThat(new ArrayList<>(f.locals.keySet())).containsExactly("a", "b", "c");
		assertThat(f.locals.get("a")).isEqualTo(1L);
		assertThat(f.locals.get("c")).isEqualTo(3L);
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 5L });
	}

	@Test
	public void test_c2_the_locals_of_a_block_are_in_scope_at_its_return_statement()
			throws Exception {
		LuaFunction main = compile("return.lua", String.join("\n", //
				"local function f()", //   1
				"  local x = 10", //       2
				"  local y = 20", //       3
				"  return y", //           4
				"end", //                  5
				"return f()")); //         6
		breakAt("return.lua", 4);
		Continuation cont = runToPause(main);
		DebugFrame f = DebugFrame.of(cont).get(0);
		assertThat(f.line).isEqualTo(4);
		// x isn't used any more, but the block hasn't ended
		assertThat(new ArrayList<>(f.locals.keySet())).containsExactly("x", "y");
		assertThat(f.locals.get("x")).isEqualTo(10L);
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 20L });
	}

	@Test
	public void test_d_a_local_shadows_another_of_the_same_name() throws Exception {
		LuaFunction main = compile("shadow.lua", String.join("\n", //
				"local x = 1", //       1
				"do", //                2
				"  local x = 2", //     3
				"  local y = x", //     4
				"end", //               5
				"return x")); //        6
		breakAt("shadow.lua", 4);
		breakAt("shadow.lua", 6);
		Continuation cont = runToPause(main);
		DebugFrame f = DebugFrame.of(cont).get(0);
		assertThat(f.line).isEqualTo(4);
		assertThat(f.locals.get("x")).isEqualTo(2L);
		cont = resumeToPause(cont);
		f = DebugFrame.of(cont).get(0);
		assertThat(f.line).isEqualTo(6);
		assertThat(f.locals.get("x")).isEqualTo(1L);
		assertThat(f.locals).doesNotContainKey("y");
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 1L });
	}

	private static final String CALLS = String.join("\n", //
			"local function inner(x)", //  1
			"  local y = x * 2", //        2
			"  return y", //               3
			"end", //                      4
			"local function outer(x)", //  5
			"  local r = inner(x)", //     6
			"  return r + 1", //           7
			"end", //                      8
			"local v = outer(1)", //       9
			"local w = v + 1", //          10
			"return w"); //                11

	@Test
	public void test_e_step_over_into_and_out() throws Exception {
		LuaFunction main = compile("calls.lua", CALLS);
		breakAt("calls.lua", 6);
		Continuation cont = runToPause(main);
		assertThat(lines(DebugFrame.of(cont))).isEqualTo("6 9");
		DebugHooks.setBreakpoint("calls.lua", 6, false);
		debugger.breakpoints.clear();

		// over the call of inner
		debugger.step(Mode.OVER);
		cont = resumeToPause(cont);
		assertThat(lines(DebugFrame.of(cont))).isEqualTo("7 9");
		assertThat(DebugFrame.of(cont).get(0).locals.get("r")).isEqualTo(2L);
		// outer's upvalue inner; the main chunk's _ENV (the globals)
		assertThat(DebugFrame.of(cont).get(0).upvalues.get("inner")).isInstanceOf(LuaFunction.class);
		assertThat(DebugFrame.of(cont).get(1).upvalues.get("_ENV")).isInstanceOf(Table.class);

		// out of outer: right after the call, then over to the next line of the main chunk
		debugger.step(Mode.OUT);
		cont = resumeToPause(cont);
		assertThat(lines(DebugFrame.of(cont))).isEqualTo("9");
		assertThat(DebugFrame.of(cont).get(0).place).isEqualTo(DebugFrame.Place.AFTER_CALL);
		debugger.step(Mode.OVER);
		cont = resumeToPause(cont);
		assertThat(lines(DebugFrame.of(cont))).isEqualTo("10");
		assertThat(DebugFrame.of(cont).get(0).locals.get("v")).isEqualTo(3L);
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 4L });

		// again, into inner and out of it
		LuaFunction again = compile("calls2.lua", CALLS);
		breakAt("calls2.lua", 6);
		cont = runToPause(again);
		debugger.breakpoints.clear();
		DebugHooks.setBreakpoint("calls2.lua", 6, false);
		debugger.step(Mode.INTO);
		cont = resumeToPause(cont);
		assertThat(lines(DebugFrame.of(cont))).isEqualTo("2 6 9");
		debugger.step(Mode.OUT);
		cont = resumeToPause(cont);
		assertThat(lines(DebugFrame.of(cont))).isEqualTo("6 9");
		assertThat(DebugFrame.of(cont).get(0).place).isEqualTo(DebugFrame.Place.AFTER_CALL);
		debugger.step(Mode.OVER);
		cont = resumeToPause(cont);
		assertThat(lines(DebugFrame.of(cont))).isEqualTo("7 9");
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 4L });
	}

	@Test
	public void test_f_an_error_caught_by_pcall_ends_the_functions_it_left() throws Exception {
		LuaFunction main = compile("pcall.lua", String.join("\n", //
				"local function bad() local t = nil; return t.x end", // 1
				"local ok = pcall(bad)", //                              2
				"local z = 1", //                                        3
				"return ok, z")); //                                     4
		debugger.step(Mode.INTO);
		// step through all of it
		Continuation cont = runToPause(main);
		List<String> stops = new ArrayList<>();
		while (true) {
			stops.add(DebugFrame.of(cont).get(0).line + "@" + debugger.depth);
			debugger.step(Mode.INTO);
			try {
				Object[] result = executor.resume(cont);
				assertThat(result).isEqualTo(new Object[] { false, 1L });
				break;
			}
			catch (CallPausedException ex) {
				cont = ex.getContinuation();
			}
		}
		// back in the caller right after pcall has returned
		assertThat(stops).containsExactly("1@1", "2@1", "1@2", "2@1", "3@1", "4@1");
	}

	@Test
	public void test_g_the_depth_counts_the_resuming_coroutines() throws Exception {
		LuaFunction main = compile("co.lua", String.join("\n", //
				"local co = coroutine.create(function(a)", // 1
				"  local b = coroutine.yield(a + 1)", //     2
				"  return b", //                             3
				"end)", //                                   4
				"local _, r1 = coroutine.resume(co, 1)", //  5
				"local _, r2 = coroutine.resume(co, 10)", // 6
				"return r1, r2")); //                        7
		debugger.step(Mode.INTO);
		DebugHooks.stepping = true;
		debugger.mode = Mode.RUN;  // calls the hooks, never stops
		Object[] result = executor.call(state, main);
		assertThat(result).isEqualTo(new Object[] { 2L, 10L });
		assertThat(debugger.hooks).containsExactly(
				"co.lua:1@1", "after co.lua:4@1", "co.lua:5@1", "co.lua:2@2", "after co.lua:5@1",
				"co.lua:6@1", "after co.lua:2@2", "co.lua:3@2", "after co.lua:6@1", "co.lua:7@1");
	}

	@Test
	public void test_h_a_line_calls_the_hook_once_and_a_loop_head_once_per_round() throws Exception {
		LuaFunction main = compile("once.lua", String.join("\n", //
				"local n = 0", //                                 1
				"if n == 0 and n < 1 then n = n + 1 end", //      2
				"while n < 3 do n = n + 1 end", //                3
				"return n")); //                                  4
		DebugHooks.stepping = true;
		Object[] result = executor.call(state, main);
		assertThat(result).isEqualTo(new Object[] { 3L });
		// line 3: the statement, then the loop head each time it comes back to test the condition
		// (n is 1 already: two rounds)
		assertThat(debugger.hooks).containsExactly(
				"once.lua:1@1", "once.lua:2@1", "once.lua:3@1", "once.lua:3@1", "once.lua:3@1",
				"once.lua:4@1");
	}

	@Test
	public void test_i_a_goto_to_the_end_of_a_block_passes_a_local() throws Exception {
		LuaFunction main = compile("goto.lua", String.join("\n", //
				"local n = 0", //                          1
				"for i = 1, 3 do", //                      2
				"  if i == 2 then goto continue end", //   3
				"  local sq = i * i", //                   4
				"  n = n + sq", //                         5
				"  ::continue::", //                       6
				"end", //                                  7
				"return n")); //                           8
		breakAt("goto.lua", 6);
		Continuation cont = runToPause(main);
		DebugFrame f = DebugFrame.of(cont).get(0);
		assertThat(f.line).isEqualTo(6);
		// sq is out of scope at a label at the end of the block
		assertThat(new ArrayList<>(f.locals.keySet())).containsExactly("n", "i");
		DebugHooks.setBreakpoint("goto.lua", 6, false);
		debugger.breakpoints.clear();
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 10L });
	}

	@Test
	public void test_j_repeat_until_sees_the_locals_of_its_block() throws Exception {
		LuaFunction main = compile("repeat.lua", String.join("\n", //
				"local n = 0", //          1
				"repeat", //               2
				"  local m = n + 1", //    3
				"  n = m", //              4
				"until m >= 3", //         5
				"return n")); //           6
		breakAt("repeat.lua", 5);
		Continuation cont = runToPause(main);
		DebugFrame f = DebugFrame.of(cont).get(0);
		assertThat(f.locals.get("m")).isEqualTo(1L);
		DebugHooks.setBreakpoint("repeat.lua", 5, false);
		debugger.breakpoints.clear();
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 3L });
	}

	@Test
	public void test_k_a_large_function_split_into_segments() throws Exception {
		StringBuilder program = new StringBuilder();
		program.append("local t = 0\n");
		for (int i = 1; i <= 40; i++) {
			program.append("t = t + ").append(i).append("\n");
		}
		program.append("local u = t\n");  // line 42
		program.append("return u\n");     // line 43
		LuaFunction main = compile("large.lua", program.toString(),
				CompilerSettings.defaultSettings().withDebugHooks(true).withNodeSizeLimit(20));
		breakAt("large.lua", 30);
		breakAt("large.lua", 43);
		Continuation cont = runToPause(main);
		DebugFrame f = DebugFrame.of(cont).get(0);
		assertThat(f.line).isEqualTo(30);
		assertThat(f.locals.get("t")).isEqualTo(406L);  // 1 + ... + 28
		cont = resumeToPause(cont);
		f = DebugFrame.of(cont).get(0);
		assertThat(f.line).isEqualTo(43);
		assertThat(f.locals.get("u")).isEqualTo(820L);
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 820L });
	}

	@Test
	public void test_l_a_breakpoint_set_before_the_chunk_is_compiled() throws Exception {
		DebugHooks.setBreakpoint("early.lua", 3, true);
		chunks.add("early.lua");
		LuaFunction main = compile("early.lua", ADD);
		debugger.breakpoints.add("early.lua:3");
		Continuation cont = runToPause(main);
		assertThat(lines(DebugFrame.of(cont))).isEqualTo("3 7");
	}


	@Test
	public void test_m_a_debugger_sets_locals_of_any_type() throws Exception {
		String code = String.join("\n", //
				"local a = 1", //
				"local b = 'x'", //
				"return a + 1, b .. 'y'");
		LuaFunction main = compile("setlocal.lua", code);
		breakAt("setlocal.lua", 3);
		Continuation cont = runToPause(main);
		DebugFrame f = DebugFrame.of(cont).get(0);
		// a constant that the compiler would otherwise fold into a + 1 = 2
		assertThat(f.setLocal("a", 10L)).isTrue();
		assertThat(f.setLocal("b", ByteString.of("z"))).isTrue();
		assertThat(f.setLocal("nope", 1L)).isFalse();
		assertThat(f.locals.get("a")).isEqualTo(10L);
		// a second change of the same frame, to another type
		assertThat(f.setLocal("a", 41.5)).isTrue();
		assertThat(DebugFrame.of(cont).get(0).locals.get("a")).isEqualTo(41.5);
		Object[] result = executor.resume(cont);
		assertThat(result[0]).isEqualTo(42.5);
		assertThat(String.valueOf(result[1])).isEqualTo("zy");
	}

	@Test
	public void test_n_a_loop_variable_and_a_local_shared_by_a_closure() throws Exception {
		String code = String.join("\n", //
				"local n = 1", //
				"local function get() return n end", //
				"local s = 0", //
				"for i = 1, 3 do", //
				"  s = s + i", //
				"end", //
				"return s, get()");
		LuaFunction main = compile("setloop.lua", code);
		breakAt("setloop.lua", 5);
		Continuation cont = runToPause(main);
		DebugFrame f = DebugFrame.of(cont).get(0);
		assertThat(f.locals.get("i")).isEqualTo(1L);
		// a float where the loop counts in integers; the loop itself goes on as before
		assertThat(f.setLocal("i", 0.5)).isTrue();
		assertThat(f.setLocal("n", 7L)).isTrue();
		assertThat(f.getLocal("n")).isEqualTo(7L);
		assertThat(f.getLocal("i")).isEqualTo(0.5);
		DebugHooks.setBreakpoint("setloop.lua", 5, false);
		debugger.breakpoints.clear();
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 5.5, 7L });
	}

	@Test
	public void test_o_a_debugger_sets_an_upvalue() throws Exception {
		String code = String.join("\n", //
				"local n = 1", //
				"local function get()", //
				"  return n", //
				"end", //
				"return get(), n");
		LuaFunction main = compile("setup.lua", code);
		breakAt("setup.lua", 3);
		Continuation cont = runToPause(main);
		DebugFrame f = DebugFrame.of(cont).get(0);
		assertThat(f.upvalues.get("n")).isEqualTo(1L);
		assertThat(f.setUpvalue("n", 5L)).isTrue();
		assertThat(f.setUpvalue("nope", 5L)).isFalse();
		assertThat(f.upvalues.get("n")).isEqualTo(5L);
		assertThat(f.getUpvalue("n")).isEqualTo(5L);
		// the caller's local n is the same variable: seen live
		assertThat(DebugFrame.of(cont).get(1).getLocal("n")).isEqualTo(5L);
		assertThat(DebugFrame.of(cont).get(1).locals.get("n")).isEqualTo(5L);
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 5L, 5L });
	}

	@Test
	public void test_o_a_debugger_reaches_the_outer_locals_a_function_does_not_use() throws Exception {
		String code = String.join("\n", //
				"local n = 1", //
				"local function other() return n end", //
				"local function get()", //
				"  return 0", //
				"end", //
				"return get(), other()");
		LuaFunction main = compile("kept.lua", code);
		breakAt("kept.lua", 4);
		Continuation cont = runToPause(main);
		DebugFrame f = DebugFrame.of(cont).get(0);
		// get doesn't use n: not one of its upvalues, but kept for a hot reload (issue #173), and
		// what n means there
		assertThat(f.upvalues).doesNotContainKey("n");
		assertThat(f.keptUpvalues.get("n")).isEqualTo(1L);
		assertThat(f.keptUpvalues.get("other")).isInstanceOf(LuaFunction.class);
		assertThat(f.getUpvalue("n")).isEqualTo(1L);
		assertThat(f.setUpvalue("n", 5L)).isTrue();
		assertThat(f.keptUpvalues.get("n")).isEqualTo(5L);
		assertThat(f.upvalues).doesNotContainKey("n");
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 0L, 5L });
	}


	@Test
	public void test_p_a_debugger_sets_a_local_of_a_caller() throws Exception {
		String code = String.join("\n", //
				"local function f()", //
				"  return 1", //
				"end", //
				"local a = 10", //
				"local b = f()", //
				"return a + b");
		LuaFunction main = compile("setcaller.lua", code);
		breakAt("setcaller.lua", 2);
		Continuation cont = runToPause(main);
		List<DebugFrame> frames = DebugFrame.of(cont);
		assertThat(frames.get(1).locals.get("a")).isEqualTo(10L);
		assertThat(frames.get(1).setLocal("a", 20L)).isTrue();
		assertThat(DebugFrame.of(cont).get(1).locals.get("a")).isEqualTo(20L);
		assertThat(DebugFrame.of(cont).get(0).line).isEqualTo(2);
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 21L });
	}


	/** The innermost frame: "line:column place". */
	private static String where(Continuation cont) {
		DebugFrame f = DebugFrame.of(cont).get(0);
		return f.line + ":" + f.column + " " + f.place;
	}

	private Continuation step(Continuation cont, Mode mode) throws Exception {
		debugger.step(mode);
		return resumeToPause(cont);
	}

	private static final String OR = String.join("\n", //
			"local function a(x)", //                 1
			"  return x", //                          2
			"end", //                                 3
			"local function b()", //                  4
			"  return 'b'", //                        5
			"end", //                                 6
			"local function f(x)", //                 7
			"  local r = a(x) or b()", //             8
			"  return r", //                          9
			"end", //                                 10
			"return f(false), f(true)"); //           11

	@Test
	public void test_q_step_out_stops_right_after_the_call_and_step_in_enters_the_next_call()
			throws Exception {
		LuaFunction main = compile("or.lua", OR);
		breakAt("or.lua", 2);
		Continuation cont = runToPause(main);
		assertThat(lines(DebugFrame.of(cont))).isEqualTo("2 8 11");
		DebugHooks.setBreakpoint("or.lua", 2, false);
		debugger.breakpoints.clear();

		// out of a: in f's statement, right after a has returned (right after "(x)")
		cont = step(cont, Mode.OUT);
		assertThat(where(cont)).isEqualTo("8:17 AFTER_CALL");
		assertThat(DebugFrame.of(cont).get(0).locals.get("x")).isEqualTo(false);
		// in: a returned false, so b is called
		cont = step(cont, Mode.INTO);
		assertThat(lines(DebugFrame.of(cont))).isEqualTo("5 8 11");
		// out of b, over the rest: line 9 with r = "b"
		cont = step(cont, Mode.OUT);
		assertThat(where(cont)).isEqualTo("8:24 AFTER_CALL");
		cont = step(cont, Mode.OVER);
		assertThat(where(cont)).isEqualTo("9:3 STATEMENT");
		assertThat(String.valueOf(DebugFrame.of(cont).get(0).locals.get("r"))).isEqualTo("b");

		// the second call of f: a returns true, so step in from right after a skips b
		breakAt("or.lua", 2);
		debugger.step(Mode.RUN);
		cont = resumeToPause(cont);
		DebugHooks.setBreakpoint("or.lua", 2, false);
		debugger.breakpoints.clear();
		assertThat(DebugFrame.of(cont).get(1).locals.get("x")).isEqualTo(true);
		cont = step(cont, Mode.OUT);
		assertThat(where(cont)).isEqualTo("8:17 AFTER_CALL");
		cont = step(cont, Mode.INTO);
		assertThat(where(cont)).isEqualTo("9:3 STATEMENT");
		Object[] result = executor.resume(cont);
		assertThat(String.valueOf(result[0])).isEqualTo("b");
		assertThat(result[1]).isEqualTo(true);
	}

	@Test
	public void test_r_nested_calls_stop_after_each() throws Exception {
		LuaFunction main = compile("nested.lua", String.join("\n", //
				"local function g() return 1 end", //          1
				"local function h() return 2 end", //          2
				"local function f(a, b) return a + b end", //  3
				"local v = f(g(), h())", //                    4
				"return v")); //                               5
		breakAt("nested.lua", 4);
		Continuation cont = runToPause(main);
		assertThat(where(cont)).isEqualTo("4:1 STATEMENT");
		DebugHooks.setBreakpoint("nested.lua", 4, false);
		debugger.breakpoints.clear();
		cont = step(cont, Mode.INTO);
		assertThat(lines(DebugFrame.of(cont))).isEqualTo("1 4");
		cont = step(cont, Mode.INTO);
		assertThat(where(cont)).isEqualTo("4:16 AFTER_CALL");
		cont = step(cont, Mode.INTO);
		assertThat(lines(DebugFrame.of(cont))).isEqualTo("2 4");
		cont = step(cont, Mode.OUT);
		assertThat(where(cont)).isEqualTo("4:21 AFTER_CALL");
		cont = step(cont, Mode.INTO);
		assertThat(lines(DebugFrame.of(cont))).isEqualTo("3 4");
		cont = step(cont, Mode.OUT);
		assertThat(where(cont)).isEqualTo("4:22 AFTER_CALL");
		cont = step(cont, Mode.OVER);
		assertThat(where(cont)).isEqualTo("5:1 STATEMENT");
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 3L });
	}

	@Test
	public void test_s_step_in_and_over_pass_calls_of_java_functions() throws Exception {
		LuaFunction main = compile("java.lua", String.join("\n", //
				"local function f() return 1 end", //    1
				"local s = tostring(1) .. type(2)", //   2
				"local t = f() + f()", //                3
				"return s, t")); //                      4
		breakAt("java.lua", 2);
		Continuation cont = runToPause(main);
		DebugHooks.setBreakpoint("java.lua", 2, false);
		debugger.breakpoints.clear();
		// no stop after tostring or type: they ran at the same depth
		cont = step(cont, Mode.INTO);
		assertThat(where(cont)).isEqualTo("3:1 STATEMENT");
		// over: no stop after the calls of f either
		cont = step(cont, Mode.OVER);
		assertThat(where(cont)).isEqualTo("4:1 STATEMENT");
		Object[] result = executor.resume(cont);
		assertThat(String.valueOf(result[0])).isEqualTo("1number");
		assertThat(result[1]).isEqualTo(2L);
	}

	@Test
	public void test_t_step_out_of_a_function_that_pcall_called() throws Exception {
		LuaFunction main = compile("pcallout.lua", String.join("\n", //
				"local function a()", //           1
				"  return 5", //                   2
				"end", //                          3
				"local ok, v = pcall(a)", //       4
				"return v")); //                   5
		breakAt("pcallout.lua", 2);
		Continuation cont = runToPause(main);
		DebugHooks.setBreakpoint("pcallout.lua", 2, false);
		debugger.breakpoints.clear();
		cont = step(cont, Mode.OUT);
		assertThat(where(cont)).isEqualTo("4:23 AFTER_CALL");
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 5L });
	}

	@Test
	public void test_u_a_pause_inside_a_statement_shows_its_line() throws Exception {
		LuaFunction main = compile("mid.lua", String.join("\n", //
				"local t = {}", //                                 1
				"setmetatable(t, {__index = function(_, k)", //    2
				"  return k * 2", //                               3
				"end})", //                                        4
				"local v = t[1] +", //                             5
				"  t[2]", //                                       6
				"return v")); //                                   7
		breakAt("mid.lua", 3);
		Continuation cont = runToPause(main);
		List<DebugFrame> frames = DebugFrame.of(cont);
		// the caller waits in the index operation of line 5, a place inside its statement
		assertThat(frames.get(1).line).isEqualTo(5);
		assertThat(frames.get(1).place).isEqualTo(DebugFrame.Place.OTHER);
		DebugHooks.setBreakpoint("mid.lua", 3, false);
		debugger.breakpoints.clear();
		// out of __index: no after-call stop for a metamethod: the next line hook, line 6
		cont = step(cont, Mode.OUT);
		assertThat(where(cont)).isEqualTo("6:0 OTHER");
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 6L });
	}

	@Test
	public void test_w_a_frame_that_waits_in_a_call_is_where_the_call_starts() throws Exception {
		LuaFunction main = compile("start.lua", String.join("\n", //
				"local M = {}", //                             1
				"function M.inner(x)", //                      2
				"  return x", //                               3
				"end", //                                      4
				"function M:m(x) local y = M.inner(x) return y end", // 5
				"local r = M:m(1) +", //                       6
				"  M", //                                      7
				"  .inner(2)", //                              8
				"return r")); //                               9
		breakAt("start.lua", 3);
		Continuation cont = runToPause(main);
		List<DebugFrame> frames = DebugFrame.of(cont);
		// at the "M" of M.inner(x) and of M:m(1), not at their "("
		assertThat(frames.get(1).line + ":" + frames.get(1).column + " " + frames.get(1).place)
				.isEqualTo("5:27 CALL");
		assertThat(frames.get(2).line + ":" + frames.get(2).column + " " + frames.get(2).place)
				.isEqualTo("6:11 CALL");
		cont = resumeToPause(cont);
		frames = DebugFrame.of(cont);
		// a call over three lines: where it starts, in its own line
		assertThat(frames.get(1).line + ":" + frames.get(1).column + " " + frames.get(1).place)
				.isEqualTo("7:3 CALL");
		DebugHooks.setBreakpoint("start.lua", 3, false);
		debugger.breakpoints.clear();
		cont = step(cont, Mode.OUT);
		assertThat(where(cont)).isEqualTo("8:12 AFTER_CALL");
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 3L });
	}

	@Test
	public void test_x_a_frame_knows_the_name_of_its_function() throws Exception {
		LuaFunction main = compile("names.lua", String.join("\n", //
				"local M = {}", //                                                1
				"function M.inner(x)", //                                         2
				"  return x", //                                                  3
				"end", //                                                         4
				"function M:m(x) local y = M.inner(x) return y end", //           5
				"local helper = function(f) local r = f() return r end", //       6
				"local r = helper(function() local v = M:m(1) return v end)", //  7
				"return r")); //                                                  8
		breakAt("names.lua", 3);
		Continuation cont = runToPause(main);
		List<String> names = new ArrayList<>();
		for (DebugFrame f : DebugFrame.of(cont)) {
			if (f.chunkName != null) {
				names.add(f.line + " " + (f.mainChunk ? "main" : "'" + f.functionName + "'"));
			}
		}
		// a method is named as the field it is assigned to; a function literal passed on has none
		assertThat(names).containsExactly("3 'M.inner'", "5 'M.m'", "7 ''", "6 'helper'", "7 main");
		DebugHooks.setBreakpoint("names.lua", 3, false);
		debugger.breakpoints.clear();
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 1L });
	}

	@Test
	public void test_x_a_frame_knows_the_name_of_its_function_also_with_a_semicolon() throws Exception {
		LuaFunction main = compile("semicolon.lua", String.join("\n", //
				"local t = {}", //                   1
				"t[\"a;b\"] = function(x)", //       2
				"  return x", //                     3
				"end", //                            4
				"return t[\"a;b\"](1)")); //         5
		breakAt("semicolon.lua", 3);
		Continuation cont = runToPause(main);
		DebugFrame f = DebugFrame.of(cont).get(0);
		assertThat(f.line).isEqualTo(3);
		assertThat(f.functionName).isEqualTo("t.a;b");
		assertThat(f.locals.get("x")).isEqualTo(1L);
		DebugHooks.setBreakpoint("semicolon.lua", 3, false);
		debugger.breakpoints.clear();
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 1L });
	}

	@Test
	public void test_y_a_continuation_the_call_has_gone_on_from_is_refused() throws Exception {
		LuaFunction main = compile("stale.lua", ADD);
		breakAt("stale.lua", 3);
		Continuation first = runToPause(main);
		Continuation second = resumeToPause(first);
		// the frames of the first pause are gone: neither shown nor changed
		assertThatThrownBy(() -> DebugFrame.of(first)).isInstanceOf(InvalidContinuationException.class);
		assertThatThrownBy(() -> HotReload.rebuild(first)).isInstanceOf(InvalidContinuationException.class);
		assertThatThrownBy(() -> HotReload.jumpTargets(first, 2)).isInstanceOf(InvalidContinuationException.class);
		assertThatThrownBy(() -> HotReload.jump(first, 2, 0)).isInstanceOf(InvalidContinuationException.class);
		assertThatThrownBy(() -> DebugFrame.of(null)).isInstanceOf(NullPointerException.class);
		// the second pause: the second round of the loop
		assertThat(DebugFrame.of(second).get(0).locals.get("s")).isEqualTo(3L);
		DebugHooks.setBreakpoint("stale.lua", 3, false);
		debugger.breakpoints.clear();
		assertThat(executor.resume(second)).isEqualTo(new Object[] { 6L });
	}

	/** The lines whose line hook a chunk calls, while a debugger steps (it never stops). */
	private String lineHooks(String chunkName, String... program) throws Exception {
		LuaFunction main = compile(chunkName, String.join("\n", program));
		DebugHooks.stepping = true;
		executor.call(state, main);
		DebugHooks.stepping = false;
		StringBuilder sb = new StringBuilder();
		for (String h : debugger.hooks) {
			if (!h.startsWith("after ")) {
				sb.append(sb.length() > 0 ? " " : "")
						.append(h.substring(h.indexOf(':') + 1, h.indexOf('@')));
			}
		}
		return sb.toString();
	}

	@Test
	public void test_v_a_loop_calls_the_hook_of_its_line_once_before_each_round() throws Exception {
		// as in PUC-Lua: once when the loop starts, then each time it comes back for the next round
		// (a breakpoint in the loop's line stops once before the first round, not twice)
		assertThat(lineHooks("nfor.lua", //
				"local n = 0", //            1
				"for i = 1, 3 do", //        2
				"  n = n + i", //            3
				"end", //                    4
				"return n")) //              5
				.isEqualTo("1 2 3 2 3 2 3 2 5");
		assertThat(lineHooks("gfor.lua", //
				"local n = 0", //                     1
				"for _, v in ipairs({1, 2}) do", //   2
				"  n = n + v", //                     3
				"end", //                             4
				"return n")) //                       5
				.isEqualTo("1 2 3 2 3 2 5");
		assertThat(lineHooks("while.lua", //
				"local n = 0", //          1
				"while n < 2 do", //       2
				"  n = n + 1", //          3
				"end", //                  4
				"return n")) //            5
				.isEqualTo("1 2 3 2 3 2 5");
		// repeat: its line too, then the body each round
		assertThat(lineHooks("repeat.lua", //
				"local n = 0", //          1
				"repeat", //               2
				"  n = n + 1", //          3
				"until n >= 2", //         4
				"return n")) //            5
				.isEqualTo("1 2 3 4 2 3 4 5");
		// a loop that doesn't run: its line once
		assertThat(lineHooks("none.lua", //
				"local n = 0", //          1
				"for i = 1, 0 do", //      2
				"  n = n + i", //          3
				"end", //                  4
				"return n")) //            5
				.isEqualTo("1 2 5");
	}

}
