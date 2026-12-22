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

import net.sandius.rembulan.LuaRuntimeException;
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
import net.sandius.rembulan.testenv.TestBase;
import org.junit.After;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

import java.util.ArrayList;
import java.util.List;

/**
 * Hot code reloading of code compiled with debug hooks: a paused call goes on in the new version
 * of its functions (from the outermost frame, each frame at the same place with its values; a
 * call not found any more drops the frames above and starts its statement again; a deleted
 * function is as if its body was: it returns nothing), and old closures run the new version.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class HotReloadTest extends TestBase {

	private final List<String> chunks = new ArrayList<>();

	@After
	public void clearHooks() {
		DebugHooks.stepping = false;
		for (String c : chunks) {
			DebugHooks.clearBreakpoints(c);
		}
	}

	private StateContext state;
	private Table env;
	private DebugHooksTest.TestDebugger debugger;
	private DirectCallExecutor executor;
	private CompilerChunkLoader loader;

	private void setUp(String name) {
		state = StateContexts.newDefaultInstance();
		env = StandardLibrary.in(RuntimeEnvironments.system()).installInto(state);
		debugger = new DebugHooksTest.TestDebugger();
		executor = DirectCallExecutor.newExecutor(() -> debugger);
		loader = CompilerChunkLoader.of(CompilerSettings.defaultSettings().withDebugHooks(true),
				"HotReloadTest_" + name);
	}

	private LuaFunction compile(String chunkName, String program) throws Exception {
		if (!chunks.contains(chunkName)) {
			chunks.add(chunkName);
		}
		return loader.loadTextChunk(new Variable(env), chunkName, program);
	}

	private void breakAt(String chunkName, int line) {
		debugger.breakpoints.add(chunkName + ":" + line);
		DebugHooks.setBreakpoint(chunkName, line, true);
	}

	private void clearBreakpoints(String chunkName) {
		debugger.breakpoints.clear();
		DebugHooks.clearBreakpoints(chunkName);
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

	// ------------------------------------------------------------------ edits

	/** An edit of the old text: replace [start, end) with text (offsets in the old text). */
	static final class Edit {
		final int start;
		final int end;
		final String text;

		Edit(int start, int end, String text) {
			this.start = start;
			this.end = end;
			this.text = text;
		}
	}

	/** Replaces the n-th (0-based) occurrence of a needle. */
	static Edit replace(String old, String needle, int n, String text) {
		int at = -1;
		for (int i = 0; i <= n; i++) {
			at = old.indexOf(needle, at + 1);
			if (at < 0) {
				throw new IllegalArgumentException("not found: " + needle);
			}
		}
		return new Edit(at, at + needle.length(), text);
	}

	static Edit replace(String old, String needle, String text) {
		return replace(old, needle, 0, text);
	}

	static Edit insertBefore(String old, String needle, String text) {
		int at = old.indexOf(needle);
		if (at < 0) {
			throw new IllegalArgumentException("not found: " + needle);
		}
		return new Edit(at, at, text);
	}

	/** The new text and the positions of an edit (ASCII text: byte columns = char columns). */
	static final class Edited implements HotReload.Positions {
		final String oldText;
		final String newText;
		final List<Edit> edits;

		Edited(String oldText, Edit... edits) {
			this.oldText = oldText;
			this.edits = new ArrayList<>();
			for (Edit e : edits) {
				this.edits.add(e);
			}
			this.edits.sort((a, b) -> Integer.compare(a.start, b.start));
			StringBuilder sb = new StringBuilder();
			int at = 0;
			for (Edit e : this.edits) {
				sb.append(oldText, at, e.start).append(e.text);
				at = e.end;
			}
			sb.append(oldText.substring(at));
			newText = sb.toString();
		}

		@Override
		public long map(int line, int column) {
			return map(line, column, false);
		}

		@Override
		public long mapBefore(int line, int column) {
			return map(line, column, true);
		}

		private long map(int line, int column, boolean before) {
			int off = offset(oldText, line, column);
			int shift = 0;
			for (Edit e : edits) {
				if (off < e.start || before && off == e.start && e.end == e.start) {
					break;
				}
				if (off < e.end) {
					return position(newText, e.start + shift);
				}
				shift += e.text.length() - (e.end - e.start);
			}
			return position(newText, off + shift);
		}

		private static int offset(String text, int line, int column) {
			int off = 0;
			for (int l = 1; l < line; l++) {
				int nl = text.indexOf('\n', off);
				if (nl < 0) {
					return text.length();
				}
				off = nl + 1;
			}
			return off + column - 1;
		}

		private static long position(String text, int offset) {
			int line = 1;
			int start = 0;
			for (int i = 0; i < offset && i < text.length(); i++) {
				if (text.charAt(i) == '\n') {
					line++;
					start = i + 1;
				}
			}
			return HotReload.position(line, offset - start + 1);
		}
	}

	/** Compiles the new text, swaps the old version for it and rebuilds the paused call. */
	private LuaFunction reload(String chunkName, LuaFunction old, Edited edited, Continuation cont)
			throws Exception {
		LuaFunction next = compile(chunkName, edited.newText);
		HotReload.swap(old.getClass(), next.getClass(), edited);
		if (cont != null) {
			HotReload.rebuild(cont);
		}
		return next;
	}

	private static Object global(Table env, String name) {
		return env.rawget(name);
	}

	// ------------------------------------------------------------------ tests

	private static final String COUNTER = String.join("\n", //
			"local n = 0", //                      1
			"counter = function()", //             2
			"  n = n + 1", //                      3
			"  return n", //                       4
			"end", //                              5
			"return counter()"); //                6

	@Test
	public void test_a_an_old_closure_runs_the_new_version_with_its_upvalues() throws Exception {
		setUp("a");
		LuaFunction main = compile("counter.lua", COUNTER);
		assertThat(executor.call(state, main)).isEqualTo(new Object[] { 1L });
		Object counter = global(env, "counter");

		Edited edited = new Edited(COUNTER, replace(COUNTER, "n + 1", "n + 10"));
		reload("counter.lua", main, edited, null);

		// the closure made by the old version: new code, same n
		assertThat(executor.call(state, counter)).isEqualTo(new Object[] { 11L });
		assertThat(executor.call(state, counter)).isEqualTo(new Object[] { 21L });
	}

	private static final String PURE = String.join("\n", //
			"local function pure(x)", //           1
			"  return x * 2", //                   2
			"end", //                              3
			"keep = pure", //                      4
			"return pure(1)"); //                  5

	@Test
	public void test_a2_a_function_without_globals_may_use_one_in_its_new_version()
			throws Exception {
		setUp("a2");
		LuaFunction main = compile("pure.lua", PURE);
		assertThat(executor.call(state, main)).isEqualTo(new Object[] { 2L });
		Object keep = global(env, "keep");

		Edited edited = new Edited(PURE, replace(PURE, "x * 2", "tostring(x * 3)"));
		reload("pure.lua", main, edited, null);
		assertThat(String.valueOf(executor.call(state, keep, 1L)[0])).isEqualTo("3");
	}

	private static final String LINES = String.join("\n", //
			"local out = {}", //                   1
			"local function f(x)", //              2
			"  local y = x * 2", //                3
			"  out[#out + 1] = y", //              4
			"  out[#out + 1] = 'old'", //          5
			"  return y", //                       6
			"end", //                              7
			"local r = f(5)", //                   8
			"return r, out[1], out[2]"); //        9

	@Test
	public void test_b_the_next_line_edited_runs_the_new_code() throws Exception {
		setUp("b");
		LuaFunction main = compile("lines.lua", LINES);
		breakAt("lines.lua", 4);
		Continuation cont = runToPause(main);
		clearBreakpoints("lines.lua");

		Edited edited = new Edited(LINES, replace(LINES, "'old'", "'new'"));
		reload("lines.lua", main, edited, cont);

		List<DebugFrame> frames = DebugFrame.of(cont);
		assertThat(frames.get(0).line).isEqualTo(4);
		assertThat(frames.get(0).locals.get("y")).isEqualTo(10L);
		assertThat(frames.get(1).line).isEqualTo(8);
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 10L, 10L, "new" });
	}

	@Test
	public void test_c_lines_inserted_above_move_the_frame() throws Exception {
		setUp("c");
		LuaFunction main = compile("insert.lua", LINES);
		breakAt("insert.lua", 4);
		Continuation cont = runToPause(main);
		clearBreakpoints("insert.lua");

		Edited edited = new Edited(LINES,
				insertBefore(LINES, "local function f", "local unused = 1\n-- a comment\n"));
		reload("insert.lua", main, edited, cont);

		List<DebugFrame> frames = DebugFrame.of(cont);
		assertThat(frames.get(0).line).isEqualTo(6);
		assertThat(frames.get(1).line).isEqualTo(10);
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 10L, 10L, "old" });
	}

	private static final String CALLS = String.join("\n", //
			"local function inner(a)", //          1
			"  local v = a + 1", //                2
			"  return v", //                       3
			"end", //                              4
			"local function outer()", //           5
			"  local r = inner(1)", //             6
			"  return r", //                       7
			"end", //                              8
			"return outer()"); //                  9

	@Test
	public void test_d_call_arguments_edited_keep_the_frame_above() throws Exception {
		setUp("d");
		LuaFunction main = compile("args.lua", CALLS);
		breakAt("args.lua", 3);
		Continuation cont = runToPause(main);
		clearBreakpoints("args.lua");

		Edited edited = new Edited(CALLS, replace(CALLS, "inner(1)", "inner(100)"),
				replace(CALLS, "return r", "return r * 10"));
		reload("args.lua", main, edited, cont);

		List<DebugFrame> frames = DebugFrame.of(cont);
		assertThat(frames.get(0).line).isEqualTo(3);
		assertThat(frames.get(0).locals.get("v")).isEqualTo(2L);
		assertThat(frames.get(1).line).isEqualTo(6);
		// inner goes on with its v = 2: r = 2, then the new return
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 20L });
	}

	@Test
	public void test_e_a_call_deleted_drops_the_frame_above_and_restarts_the_statement()
			throws Exception {
		setUp("e");
		LuaFunction main = compile("deleted.lua", CALLS);
		breakAt("deleted.lua", 3);
		Continuation cont = runToPause(main);
		clearBreakpoints("deleted.lua");

		Edited edited = new Edited(CALLS, replace(CALLS, "inner(1)", "7"));
		reload("deleted.lua", main, edited, cont);

		List<DebugFrame> frames = DebugFrame.of(cont);
		assertThat(frames.get(0).line).isEqualTo(6);
		assertThat(frames.get(0).place).isEqualTo(DebugFrame.Place.STATEMENT);
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 7L });
	}

	@Test
	public void test_f_a_function_deleted_returns_nothing_at_once() throws Exception {
		setUp("f");
		String program = String.join("\n", //
				"local M = {}", //                     1
				"function M.inner(a)", //              2
				"  local v = a + 1", //                3
				"  return v", //                       4
				"end", //                              5
				"local function outer()", //           6
				"  local r = M.inner(1)", //           7
				"  return r, M.inner(2)", //           8
				"end", //                              9
				"return outer()"); //                  10
		LuaFunction main = compile("fn.lua", program);
		breakAt("fn.lua", 4);
		Continuation cont = runToPause(main);
		clearBreakpoints("fn.lua");

		// M.inner is gone, as if its body had been deleted: the paused call returns nothing, the
		// caller is right after it, as after a step out; M still holds the old closure, which does
		// nothing
		Edited edited = new Edited(program,
				replace(program, "function M.inner(a)\n  local v = a + 1\n  return v\nend\n", ""));
		reload("fn.lua", main, edited, cont);

		List<DebugFrame> frames = DebugFrame.of(cont);
		assertThat(frames.get(0).line).isEqualTo(3);
		assertThat(frames.get(0).column).isEqualTo(23);
		assertThat(frames.get(0).place).isEqualTo(DebugFrame.Place.AFTER_CALL);
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { null });
	}

	@Test
	public void test_f0_a_local_function_deleted_its_caller_is_right_after_the_call()
			throws Exception {
		setUp("f0");
		LuaFunction main = compile("localfn.lua", CALLS);
		breakAt("localfn.lua", 3);
		Continuation cont = runToPause(main);
		clearBreakpoints("localfn.lua");

		// the call inner(1) is a call of a global now; the paused one returns nothing, and outer is
		// right after it, as after a step out (its statement doesn't start again)
		Edited edited = new Edited(CALLS,
				replace(CALLS, "local function inner(a)\n  local v = a + 1\n  return v\nend\n", ""));
		reload("localfn.lua", main, edited, cont);

		List<DebugFrame> frames = DebugFrame.of(cont);
		assertThat(frames.get(0).line).isEqualTo(2);
		assertThat(frames.get(0).column).isEqualTo(21);
		assertThat(frames.get(0).place).isEqualTo(DebugFrame.Place.AFTER_CALL);
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { null });
	}

	@Test
	public void test_f1_a_jump_in_the_caller_of_a_deleted_function() throws Exception {
		setUp("f1");
		String program = String.join("\n", //
				"local M = {}", //                     1
				"function M.inner(a)", //              2
				"  return a + 1", //                   3
				"end", //                              4
				"local n = 0", //                      5
				"local r = M.inner(1)", //             6
				"n = n + 1", //                        7
				"return r, n"); //                     8
		LuaFunction main = compile("fnjump.lua", program);
		breakAt("fnjump.lua", 3);
		Continuation cont = runToPause(main);
		clearBreakpoints("fnjump.lua");

		Edited edited = new Edited(program,
				replace(program, "function M.inner(a)\n  return a + 1\nend\n", ""));
		reload("fnjump.lua", main, edited, cont);

		// the caller is the innermost frame shown; a jump there drops the deleted function's call
		assertThat(HotReload.jumpTargets(cont, 4)).containsExactly(1);
		assertThat(HotReload.jump(cont, 4, 0)).isTrue();
		assertThat(DebugFrame.of(cont).get(0).line).isEqualTo(4);
		assertThat(DebugFrame.of(cont).get(0).place).isEqualTo(DebugFrame.Place.STATEMENT);
		// (the new line 4, "n = n + 1"): the rest of line 3 is skipped, r stays nil
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { null, 1L });
	}

	@Test
	public void test_f2_a_closure_of_a_deleted_function_does_nothing() throws Exception {
		setUp("f2");
		String program = String.join("\n", //
				"local function helper() print('old code'); return 5 end", //  1
				"local t = {f = helper}", //                                   2
				"local x = 0", //                                              3
				"x = t.f()", //                                                4
				"return x, select('#', t.f())"); //                            5
		LuaFunction main = compile("closure.lua", program);
		breakAt("closure.lua", 3);
		Continuation cont = runToPause(main);
		clearBreakpoints("closure.lua");

		// t.f keeps the closure of the old helper: it runs no old code and returns no values
		Edited edited = new Edited(program,
				replace(program, "local function helper() print('old code'); return 5 end", ""));
		reload("closure.lua", main, edited, cont);
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { null, 0L });
	}

	private static final String NAMES = String.join("\n", //
			"local count = 3", //                  1
			"local a, b = 'first', 'second'", //   2
			"local function show()", //            3
			"  return a .. b", //                  4
			"end", //                              5
			"local s = show()", //                 6
			"return count, s, a, b"); //           7

	@Test
	public void test_g_a_renamed_local_keeps_its_value() throws Exception {
		setUp("g");
		LuaFunction main = compile("rename.lua", NAMES);
		breakAt("rename.lua", 6);
		Continuation cont = runToPause(main);
		clearBreakpoints("rename.lua");

		// count is total now (and it is set to 99 in the new text: that line has run already)
		Edited edited = new Edited(NAMES, replace(NAMES, "count = 3", "total = 99"),
				replace(NAMES, "return count", "return total"));
		reload("rename.lua", main, edited, cont);

		assertThat(DebugFrame.of(cont).get(0).locals.get("total")).isEqualTo(3L);
		assertThat(DebugFrame.of(cont).get(0).locals.containsKey("count")).isFalse();
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 3L, "firstsecond", "first", "second" });
	}

	@Test
	public void test_h_swapped_names_keep_their_values_by_declaration() throws Exception {
		setUp("h");
		LuaFunction main = compile("swap.lua", NAMES);
		breakAt("swap.lua", 6);
		Continuation cont = runToPause(main);
		clearBreakpoints("swap.lua");

		// the declaration "a, b" becomes "b, a" (one edit per name, as an editor sends them): the
		// first local (value 'first') is b now; the uses are swapped too, so show() returns the
		// same text
		Edited edited = new Edited(NAMES, replace(NAMES, "a", 2, "b"), replace(NAMES, "b", 0, "a"),
				replace(NAMES, "a .. b", "b .. a"), replace(NAMES, "s, a, b", "s, b, a"));
		reload("swap.lua", main, edited, cont);

		assertThat(String.valueOf(DebugFrame.of(cont).get(0).locals.get("b"))).isEqualTo("first");
		assertThat(String.valueOf(DebugFrame.of(cont).get(0).locals.get("a"))).isEqualTo("second");
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 3L, "firstsecond", "first", "second" });
	}

	@Test
	public void test_h2_names_swapped_in_one_edit_go_by_name() throws Exception {
		setUp("h2");
		LuaFunction main = compile("swap2.lua", NAMES);
		breakAt("swap2.lua", 6);
		Continuation cont = runToPause(main);
		clearBreakpoints("swap2.lua");

		// one edit replaces both names: no rename to tell, so the values go by name
		Edited edited = new Edited(NAMES, replace(NAMES, "a, b =", "b, a ="));
		reload("swap2.lua", main, edited, cont);

		assertThat(String.valueOf(DebugFrame.of(cont).get(0).locals.get("a"))).isEqualTo("first");
		assertThat(String.valueOf(DebugFrame.of(cont).get(0).locals.get("b"))).isEqualTo("second");
	}

	@Test
	public void test_i_a_new_local_is_nil() throws Exception {
		setUp("i");
		LuaFunction main = compile("newlocal.lua", NAMES);
		breakAt("newlocal.lua", 6);
		Continuation cont = runToPause(main);
		clearBreakpoints("newlocal.lua");

		// its value needs a call: the declaration doesn't run
		Edited edited = new Edited(NAMES,
				insertBefore(NAMES, "local function show", "local extra = tostring(5)\n"),
				replace(NAMES, "return count", "return extra == nil, count"));
		reload("newlocal.lua", main, edited, cont);

		assertThat(DebugFrame.of(cont).get(0).line).isEqualTo(7);
		assertThat(DebugFrame.of(cont).get(0).locals.containsKey("extra")).isTrue();
		assertThat(DebugFrame.of(cont).get(0).locals.get("extra")).isNull();
		assertThat(executor.resume(cont))
				.isEqualTo(new Object[] { true, 3L, "firstsecond", "first", "second" });
	}

	private static final String GENERIC = String.join("\n", //
			"local t = {}", //                     1
			"local n = 0", //                      2
			"n = n + 1", //                        3
			"return n"); //                        4

	private static final String LOOP = String.join("\n", //
			"local sum = 0", //                    1
			"for i = 1, 3 do", //                  2
			"  sum = sum + i", //                  3
			"end", //                              4
			"return sum"); //                      5

	@Test
	public void test_j_a_running_loop_keeps_its_state_the_new_header_waits() throws Exception {
		setUp("j");
		LuaFunction main = compile("loop.lua", LOOP);
		breakAt("loop.lua", 3);
		Continuation cont = runToPause(main);
		clearBreakpoints("loop.lua");

		Edited edited = new Edited(LOOP, replace(LOOP, "1, 3", "1, 100"),
				replace(LOOP, "sum + i", "sum + i * 10"));
		reload("loop.lua", main, edited, cont);

		assertThat(DebugFrame.of(cont).get(0).locals.get("i")).isEqualTo(1L);
		// i = 1 .. 3 with the new body
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 60L });
	}

	@Test
	public void test_k_a_new_loop_around_the_place_is_an_error_at_its_end() throws Exception {
		setUp("k");
		LuaFunction main = compile("newloop.lua", LOOP);
		breakAt("newloop.lua", 5);
		Continuation cont = runToPause(main);
		clearBreakpoints("newloop.lua");

		Edited edited = new Edited(LOOP,
				insertBefore(LOOP, "return sum", "for j = 1, 2 do\n  sum = sum + 1\nend\n"));
		reload("newloop.lua", main, edited, cont);
		// the frame stays at its statement (line 5): the new loop is before it
		assertThat(DebugFrame.of(cont).get(0).line).isEqualTo(8);
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 6L });

		// the place inside a new numeric loop: a Lua error at the loop's end, no Java exception
		setUp("k2");
		main = compile("newloop2.lua", GENERIC);
		breakAt("newloop2.lua", 3);
		cont = runToPause(main);
		clearBreakpoints("newloop2.lua");
		edited = new Edited(GENERIC, insertBefore(GENERIC, "n = n + 1", "for j = 1, 2 do\n  "),
				insertBefore(GENERIC, "return n", "end\n"));
		reload("newloop2.lua", main, edited, cont);
		assertThat(DebugFrame.of(cont).get(0).line).isEqualTo(4);
		try {
			executor.resume(cont);
			throw new AssertionError("no error");
		}
		catch (CallException ex) {
			assertThat(ex.getCause()).isInstanceOf(LuaRuntimeException.class);
			assertThat(ex.getCause().getMessage()).contains("nil");
		}
	}

	@Test
	public void test_l_a_new_generic_for_around_the_place_errors_at_its_end() throws Exception {
		setUp("l");
		LuaFunction main = compile("generic.lua", GENERIC);
		breakAt("generic.lua", 3);
		Continuation cont = runToPause(main);
		clearBreakpoints("generic.lua");

		Edited edited = new Edited(GENERIC, insertBefore(GENERIC, "n = n + 1", "for k, v in pairs({1, 2}) do\n  "),
				insertBefore(GENERIC, "return n", "end\n"));
		reload("generic.lua", main, edited, cont);
		assertThat(DebugFrame.of(cont).get(0).line).isEqualTo(4);
		try {
			executor.resume(cont);
			throw new AssertionError("no error");
		}
		catch (CallException ex) {
			assertThat(ex.getCause()).isInstanceOf(LuaRuntimeException.class);
			assertThat(ex.getCause().getMessage()).contains("attempt to call a nil value");
		}
	}

	private static final String TEMPS = String.join("\n", //
			"local function inner()", //           1
			"  return 5", //                       2
			"end", //                              3
			"local function pair(x, y)", //        4
			"  return tostring(x) .. ',' .. tostring(y)", // 5
			"end", //                              6
			"local a, c = 1, 2", //                7
			"local r = pair(a, inner())", //       8
			"return r"); //                        9

	@Test
	public void test_m_temporaries_computed_before_the_call_are_carried_new_ones_are_nil()
			throws Exception {
		setUp("m");
		LuaFunction main = compile("temps.lua", TEMPS);
		breakAt("temps.lua", 2);
		Continuation cont = runToPause(main);
		clearBreakpoints("temps.lua");

		// an edit elsewhere: a's value (computed before the call) is carried
		Edited edited = new Edited(TEMPS, replace(TEMPS, "return r", "return r .. '!'"));
		reload("temps.lua", main, edited, cont);
		assertThat(DebugFrame.of(cont).get(1).line).isEqualTo(8);
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { "1,5!" });

		// a changed to c: the value of c was not computed: nil
		setUp("m2");
		main = compile("temps2.lua", TEMPS);
		breakAt("temps2.lua", 2);
		cont = runToPause(main);
		clearBreakpoints("temps2.lua");
		edited = new Edited(TEMPS, replace(TEMPS, "pair(a,", "pair(c,"));
		reload("temps2.lua", main, edited, cont);
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { "nil,5" });
	}

	@Test
	public void test_n_a_frame_mid_statement_after_a_call_goes_on_there() throws Exception {
		setUp("n");
		LuaFunction main = compile("mid.lua", TEMPS);
		breakAt("mid.lua", 2);
		Continuation cont = runToPause(main);
		clearBreakpoints("mid.lua");
		// step out of inner: stops right after it returned, in line 8
		debugger.step(DebugHooksTest.Mode.OUT);
		cont = resumeToPause(cont);
		assertThat(DebugFrame.of(cont).get(0).place).isEqualTo(DebugFrame.Place.AFTER_CALL);
		debugger.step(DebugHooksTest.Mode.RUN);

		Edited edited = new Edited(TEMPS, replace(TEMPS, "',' ..", "';' .."));
		reload("mid.lua", main, edited, cont);
		assertThat(DebugFrame.of(cont).get(0).place).isEqualTo(DebugFrame.Place.AFTER_CALL);
		assertThat(DebugFrame.of(cont).get(0).line).isEqualTo(8);
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { "1;5" });
	}

	@Test
	public void test_o_two_calls_of_one_file_are_both_rebuilt() throws Exception {
		setUp("o");
		LuaFunction main1 = compile("two.lua", LINES);
		LuaFunction main2 = compile("two.lua", LINES);
		breakAt("two.lua", 4);
		Continuation cont1 = runToPause(main1);
		Continuation cont2 = runToPause(main2);
		clearBreakpoints("two.lua");

		Edited edited = new Edited(LINES, replace(LINES, "'old'", "'new'"));
		reload("two.lua", main1, edited, cont1);
		reload("two.lua", main2, edited, cont2);
		assertThat(executor.resume(cont1)).isEqualTo(new Object[] { 10L, 10L, "new" });
		assertThat(executor.resume(cont2)).isEqualTo(new Object[] { 10L, 10L, "new" });
	}

	private static final String COROUTINE = String.join("\n", //
			"local co = coroutine.wrap(function()", // 1
			"  local x = 1", //                    2
			"  coroutine.yield(x)", //             3
			"  return x + 1", //                   4
			"end)", //                             5
			"local first = co()", //               6
			"local second = co()", //              7
			"return first, second"); //            8

	@Test
	public void test_p_a_suspended_coroutine_is_rebuilt_when_resumed() throws Exception {
		setUp("p");
		LuaFunction main = compile("co.lua", COROUTINE);
		breakAt("co.lua", 7);
		Continuation cont = runToPause(main);
		clearBreakpoints("co.lua");

		Edited edited = new Edited(COROUTINE, replace(COROUTINE, "x + 1", "x + 100"));
		reload("co.lua", main, edited, cont);
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 1L, 101L });
	}

	@Test
	public void test_q_a_statement_deleted_in_a_loop_goes_on_with_the_loop() throws Exception {
		setUp("q");
		String loop = String.join("\n", //
				"local sum = 0", //                  1
				"for i = 1, 3 do", //                2
				"  sum = sum + i", //                3
				"  sum = sum + 100", //              4
				"end", //                            5
				"return sum"); //                    6
		LuaFunction main = compile("del.lua", loop);
		breakAt("del.lua", 4);
		Continuation cont = runToPause(main);
		clearBreakpoints("del.lua");

		Edited edited = new Edited(loop, replace(loop, "  sum = sum + 100\n", ""));
		reload("del.lua", main, edited, cont);
		// at the end of the loop's body: the loop goes on
		assertThat(DebugFrame.of(cont).get(0).line).isEqualTo(4);
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 6L });
	}

	@Test
	public void test_r_jump_to_another_statement() throws Exception {
		setUp("r");
		LuaFunction main = compile("jump.lua", LINES);
		breakAt("jump.lua", 4);
		Continuation cont = runToPause(main);
		clearBreakpoints("jump.lua");

		assertThat(HotReload.jumpTargets(cont, 5)).containsExactly(3);
		assertThat(HotReload.jump(cont, 5, 0)).isTrue();
		assertThat(DebugFrame.of(cont).get(0).line).isEqualTo(5);
		assertThat(DebugFrame.of(cont).get(0).locals.get("y")).isEqualTo(10L);
		// line 4 skipped
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 10L, "old", null });
	}

	private static final String CALL_STATEMENT = String.join("\n", //
			"local function inner(a)", //          1
			"  local v = a + 1", //                2
			"  return v", //                       3
			"end", //                              4
			"local function outer()", //           5
			"  local r = 0", //                    6
			"  inner(1)", //                       7
			"  return r", //                       8
			"end", //                              9
			"return outer()"); //                  10

	@Test
	public void test_s_text_in_front_of_a_paused_call_keeps_its_frame() throws Exception {
		setUp("s");
		LuaFunction main = compile("front.lua", CALL_STATEMENT);
		breakAt("front.lua", 3);
		Continuation cont = runToPause(main);
		clearBreakpoints("front.lua");

		// the call statement gets "local s = " in front (inserted where it started): the same call
		Edited edited = new Edited(CALL_STATEMENT,
				insertBefore(CALL_STATEMENT, "inner(1)", "local s = "),
				replace(CALL_STATEMENT, "return r", "return s"));
		reload("front.lua", main, edited, cont);

		List<DebugFrame> frames = DebugFrame.of(cont);
		assertThat(frames.get(0).line).isEqualTo(3);
		assertThat(frames.get(0).locals.get("v")).isEqualTo(2L);
		assertThat(frames.get(1).line).isEqualTo(7);
		// inner returns its 2 into the new local s
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 2L });
	}

	@Test
	public void test_s2_text_in_front_of_the_paused_statement_keeps_the_place() throws Exception {
		setUp("s2");
		LuaFunction main = compile("front2.lua", CALL_STATEMENT);
		breakAt("front2.lua", 7);
		Continuation cont = runToPause(main);
		clearBreakpoints("front2.lua");

		Edited edited = new Edited(CALL_STATEMENT,
				insertBefore(CALL_STATEMENT, "inner(1)", "local s = "),
				replace(CALL_STATEMENT, "return r", "return s"));
		reload("front2.lua", main, edited, cont);

		// still at the start of the statement (not the one after it): it runs, with s
		assertThat(DebugFrame.of(cont).get(0).line).isEqualTo(7);
		assertThat(DebugFrame.of(cont).get(0).place).isEqualTo(DebugFrame.Place.STATEMENT);
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 2L });
	}


	// --------------------------------- outer locals of a new version (issue #173)

	private static final String MODULE = String.join("\n", //
			"local base = 41", //                          1
			"local unused = 7", //                         2
			"local function helper() return base end", //  3
			"local M = {}", //                             4
			"function M.f() return 1 end", //              5
			"function M.set(v) base = v end", //           6
			"return M"); //                                7

	@Test
	public void test_t_a_new_version_may_use_an_outer_local_it_did_not_use_before()
			throws Exception {
		setUp("t");
		LuaFunction main = compile("module.lua", MODULE);
		Table m = (Table) executor.call(state, main)[0];

		// the main chunk has returned: its locals live on in the closures it made
		Edited edited = new Edited(MODULE,
				replace(MODULE, "return 1 end", "return helper() + 1, unused end"));
		LuaFunction next = compile("module.lua", edited.newText);
		HotReload.Result r = HotReload.swap(main.getClass(), next.getClass(), edited);
		assertThat(r.newUpvalues).isEmpty();

		assertThat(executor.call(state, m.rawget("f"))).isEqualTo(new Object[] { 42L, 7L });
		// the same base as the other functions
		executor.call(state, m.rawget("set"), 1L);
		assertThat(executor.call(state, m.rawget("f"))).isEqualTo(new Object[] { 2L, 7L });
	}

	private static final String GAME = String.join("\n", //
			"local count = 0", //                                1
			"local function bump() count = count + 1 end", //    2
			"local function tick() return 0 end", //             3
			"local t = 0", //                                    4
			"for i = 1, 3 do", //                                5
			"  t = t + tick()", //                               6
			"end", //                                            7
			"return t, count"); //                               8

	@Test
	public void test_u_a_new_version_shares_the_outer_local_of_a_paused_caller()
			throws Exception {
		setUp("u");
		LuaFunction main = compile("game.lua", GAME);
		breakAt("game.lua", 6);
		Continuation cont = runToPause(main);
		clearBreakpoints("game.lua");

		Edited edited = new Edited(GAME, replace(GAME, "return 0 end", "bump() return 1 end"));
		reload("game.lua", main, edited, cont);
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 3L, 3L });
	}

	private static final String GROWS = String.join("\n", //
			"local M = {}", //                     1
			"function M.f() return 1 end", //      2
			"function M.g() return 2 end", //      3
			"return M"); //                        4

	@Test
	public void test_v_an_outer_local_new_in_the_reload_is_nil_and_reported() throws Exception {
		setUp("v");
		LuaFunction main = compile("grows.lua", GROWS);
		Table m = (Table) executor.call(state, main)[0];

		Edited edited = new Edited(GROWS, insertBefore(GROWS, "local M", "local extra = 5\n"),
				replace(GROWS, "return 1 end", "return extra end"));
		LuaFunction next = compile("grows.lua", edited.newText);
		HotReload.Result r = HotReload.swap(main.getClass(), next.getClass(), edited);
		// M.g sees extra too (a debug compile keeps it), but doesn't use it: not reported
		assertThat(r.newUpvalues.size()).isEqualTo(1);
		assertThat(r.newUpvalues.get(0).function).isEqualTo("M.f");
		assertThat(r.newUpvalues.get(0).line).isEqualTo(3);
		assertThat(r.newUpvalues.get(0).name).isEqualTo("extra");
		// the top-level code doesn't run again: extra stays nil
		assertThat(executor.call(state, m.rawget("f"))).isEqualTo(new Object[] { null });
	}

	@Test
	public void test_w_the_debug_library_sees_only_the_upvalues_the_code_uses() throws Exception {
		setUp("w");
		env = StandardLibrary.in(RuntimeEnvironments.system()).withDebug(true).installInto(state);
		LuaFunction main = compile("upvalues.lua", String.join("\n", //
				"local a, b = 1, 2", //
				"local function f() return b end", //
				"local function g() local function h() return a end return h end", //
				"local function up(fn, i)", //
				"  local n, v = debug.getupvalue(fn, i)", //
				"  return tostring(n) .. '=' .. tostring(v)", //
				"end", //
				"return up(f, 1), up(f, 2), up(g, 1), up(g, 2), up(g(), 1), up(g(), 2)"));
		// as without debug hooks: f has b, g has a (for h), h has a; no _ENV, no other local
		assertThat(executor.call(state, main)).isEqualTo(
				new Object[] { "b=2", "nil=nil", "a=1", "nil=nil", "a=1", "nil=nil" });
	}

	// --------------------------------- declarations a paused call has passed (issue #175)

	private static final String TICKS = String.join("\n", //
			"local count = 0", //                          1
			"local function tick() return 0 end", //       2
			"for i = 1, 3 do", //                          3
			"  count = count + tick()", //                 4
			"end", //                                      5
			"return count"); //                            6

	@Test
	public void test_x_a_new_local_function_the_paused_call_has_passed_is_there()
			throws Exception {
		setUp("x");
		LuaFunction main = compile("ticks.lua", TICKS);
		breakAt("ticks.lua", 4);
		Continuation cont = runToPause(main);
		clearBreakpoints("ticks.lua");

		Edited edited = new Edited(TICKS,
				insertBefore(TICKS, "local function tick", "local function helper() return 1 end\n"),
				replace(TICKS, "return 0 end", "return helper() end"));
		LuaFunction next = compile("ticks.lua", edited.newText);
		HotReload.Result r = HotReload.swap(main.getClass(), next.getClass(), edited);
		assertThat(r.newUpvalues.size()).isEqualTo(1);
		HotReload.Rebuild rebuild = HotReload.rebuildWithReport(cont);
		assertThat(rebuild.changed).isTrue();
		assertThat(rebuild.declared).containsExactly(r.newUpvalues.get(0));
		assertThat(rebuild.unsetFields).isEmpty();

		assertThat(DebugFrame.of(cont).get(0).locals.get("helper")).isInstanceOf(LuaFunction.class);
		// the old closure tick has the same helper
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 3L });
	}

	@Test
	public void test_x0_a_resume_rebuilds_and_declares_too() throws Exception {
		setUp("x0");
		LuaFunction main = compile("ticks.lua", TICKS);
		breakAt("ticks.lua", 4);
		Continuation cont = runToPause(main);
		clearBreakpoints("ticks.lua");

		Edited edited = new Edited(TICKS,
				insertBefore(TICKS, "local function tick", "local function helper() return 1 end\n"),
				replace(TICKS, "return 0 end", "return helper() end"));
		LuaFunction next = compile("ticks.lua", edited.newText);
		HotReload.swap(main.getClass(), next.getClass(), edited);
		// no rebuild: the coroutine is rebuilt when it is resumed
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 3L });
	}

	private static final String INSIDE = String.join("\n", //
			"local function tick()", //            1
			"  local x = 1", //                    2
			"  return x", //                       3
			"end", //                              4
			"local t = 0", //                      5
			"for i = 1, 3 do", //                  6
			"  t = t + tick()", //                 7
			"end", //                              8
			"return t"); //                        9

	@Test
	public void test_x1_a_paused_function_gets_the_new_local_function_of_its_caller()
			throws Exception {
		setUp("x1");
		LuaFunction main = compile("inside.lua", INSIDE);
		breakAt("inside.lua", 3);
		Continuation cont = runToPause(main);
		clearBreakpoints("inside.lua");

		Edited edited = new Edited(INSIDE,
				insertBefore(INSIDE, "local function tick", "local function double(v) return 2 * v end\n"),
				replace(INSIDE, "return x", "return double(x)"));
		reload("inside.lua", main, edited, cont);
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 6L });
	}

	private static final String SHOW = String.join("\n", //
			"local function show() return nil end", //    1
			"local s = show()", //                        2
			"return s"); //                               3

	@Test
	public void test_x2_new_locals_with_constants_and_an_empty_table_are_there() throws Exception {
		setUp("x2");
		LuaFunction main = compile("show.lua", SHOW);
		breakAt("show.lua", 2);
		Continuation cont = runToPause(main);
		clearBreakpoints("show.lua");

		Edited edited = new Edited(SHOW,
				insertBefore(SHOW, "local function show", "local n, f, neg, str, yes, no, t ="
						+ " 10, 1.5, -2, 'a;b,c=:', true, false, {}\nlocal late = tostring(1)\n"),
				replace(SHOW, "return nil end",
						"t.k = 1 return { n, f, neg, str, yes, no, t.k, late } end"),
				replace(SHOW, "return s", "return table.unpack(s, 1, 8)"));
		LuaFunction next = compile("show.lua", edited.newText);
		HotReload.Result r = HotReload.swap(main.getClass(), next.getClass(), edited);
		HotReload.Rebuild rebuild = HotReload.rebuildWithReport(cont);
		List<String> declared = new ArrayList<>();
		for (HotReload.NewUpvalue u : r.newUpvalues) {
			declared.add(u.name + "=" + rebuild.declared.contains(u));
		}
		assertThat(declared).containsExactly("f=true", "late=false", "n=true", "neg=true", "no=true",
				"str=true", "t=true", "yes=true");

		// late needs a call: nil
		assertThat(executor.resume(cont)).isEqualTo(
				new Object[] { 10L, 1.5, -2L, "a;b,c=:", true, false, 1L, null });
	}

	private static final String DIRECT = String.join("\n", //
			"local count = 0", //                     1
			"local function tick() return 0 end", //  2
			"count = count + tick()", //              3
			"return count"); //                       4

	@Test
	public void test_x3_a_new_local_function_no_closure_keeps_is_there() throws Exception {
		setUp("x3");
		LuaFunction main = compile("direct.lua", DIRECT);
		breakAt("direct.lua", 3);
		Continuation cont = runToPause(main);
		clearBreakpoints("direct.lua");

		// right in front of the paused statement, which keeps its place
		Edited edited = new Edited(DIRECT,
				insertBefore(DIRECT, "count = count", "local function two() return 2 end\n"),
				replace(DIRECT, "return count", "return count + two()"));
		reload("direct.lua", main, edited, cont);
		assertThat(DebugFrame.of(cont).get(0).line).isEqualTo(4);
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 2L });
	}

	private static final String FIELDS = String.join("\n", //
			"local M = {}", //                     1
			"function M.f() return 1 end", //      2
			"local t = 0", //                      3
			"for i = 1, 3 do", //                  4
			"  t = t + M.f()", //                  5
			"end", //                              6
			"return t"); //                        7

	@Test
	public void test_x4_new_functions_in_fields_and_globals_the_paused_call_has_passed_are_there()
			throws Exception {
		setUp("x4");
		LuaFunction main = compile("fields.lua", FIELDS);
		breakAt("fields.lua", 5);
		Continuation cont = runToPause(main);
		clearBreakpoints("fields.lua");

		Edited edited = new Edited(FIELDS,
				insertBefore(FIELDS, "local t = 0", "function M.g() return 10 end\n"
						+ "function M:h() return self.g() + 100 end\n"
						+ "function G() return 1000 end\n"),
				replace(FIELDS, "return 1 end", "return M:h() + G() end"));
		LuaFunction next = compile("fields.lua", edited.newText);
		HotReload.swap(main.getClass(), next.getClass(), edited);
		assertThat(HotReload.rebuildWithReport(cont).unsetFields).isEmpty();

		assertThat(global(env, "G")).isInstanceOf(LuaFunction.class);
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 3330L });
	}

	private static final String KEEPS = String.join("\n", //
			"local M = {}", //                                                   1
			"M.g = function() return 5 end", //                                  2
			"local P = setmetatable({}, { __newindex = function(t, k, v)", //    3
			"  rawset(t, k, 'proxy') end })", //                                 4
			"local t = 0", //                                                    5
			"for i = 1, 2 do", //                                                6
			"  t = t + 1", //                                                    7
			"end", //                                                            8
			"return t"); //                                                      9

	@Test
	public void test_x5_a_field_with_a_value_a_metamethod_an_ended_block_are_left() throws Exception {
		setUp("x5");
		LuaFunction main = compile("keeps.lua", KEEPS);
		breakAt("keeps.lua", 7);
		Continuation cont = runToPause(main);
		clearBreakpoints("keeps.lua");

		Edited edited = new Edited(KEEPS,
				insertBefore(KEEPS, "local t = 0", "function M.g() return 50 end\n"
						+ "function P.h() return 7 end\n"
						+ "do function M.k() return 9 end end\n"),
				replace(KEEPS, "return t", "function M.late() return 3 end\n"
						+ "return t, M.g(), rawget(P, 'h'), M.k, M.late()"));
		LuaFunction next = compile("keeps.lua", edited.newText);
		HotReload.swap(main.getClass(), next.getClass(), edited);
		HotReload.Rebuild rebuild = HotReload.rebuildWithReport(cont);
		// M.g has a value: kept; M.late comes after the place: the code sets it
		List<String> unset = new ArrayList<>();
		for (HotReload.NewField f : rebuild.unsetFields) {
			unset.add(f.name + "@" + f.line);
		}
		assertThat(unset).containsExactly("P.h@6", "M.k@7");

		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 2L, 5L, null, null, 3L });
	}

	private static final String RECURSIVE = String.join("\n", //
			"local function rec(n)", //                                 1
			"  local base = n", //                                      2
			"  local function get() return base end", //                3
			"  if n > 0 then return rec(n - 1) + get() end", //         4
			"  return get()", //                                        5
			"end", //                                                   6
			"return rec(1)"); //                                        7

	@Test
	public void test_x6_each_paused_call_gets_its_own_new_local() throws Exception {
		setUp("x6");
		LuaFunction main = compile("rec.lua", RECURSIVE);
		breakAt("rec.lua", 5);
		Continuation cont = runToPause(main);
		clearBreakpoints("rec.lua");

		Edited edited = new Edited(RECURSIVE,
				insertBefore(RECURSIVE, "  local function get",
						"  local function scale() return base * 10 end\n"),
				replace(RECURSIVE, "return base end", "return scale() end"));
		reload("rec.lua", main, edited, cont);
		// rec(0): 0, rec(1): 0 + 10
		assertThat(executor.resume(cont)).isEqualTo(new Object[] { 10L });
	}

}
