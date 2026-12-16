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

package net.sandius.rembulan.runtime;

import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.Variable;
import net.sandius.rembulan.compiler.CompilerChunkLoader;
import net.sandius.rembulan.compiler.CompilerSettings;
import net.sandius.rembulan.env.RuntimeEnvironments;
import net.sandius.rembulan.exec.CallException;
import net.sandius.rembulan.exec.CallPausedException;
import net.sandius.rembulan.exec.Continuation;
import net.sandius.rembulan.exec.DirectCallExecutor;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.lib.StandardLibrary;
import org.junit.Test;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * After a call was paused and resumed, its callers are not in the Java stack of an error it
 * raises: the error passes them on its way out, and they are added to it
 * ({@link SuspendedCallers}), with their chunks and the lines of the calls they waited for.
 */
public class SuspendedCallersTest {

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

	private static final String CHUNK = "callers.lua";

	private StateContext state;
	private int pauses;

	private LuaFunction load(String program, CompilerSettings settings) throws Exception {
		state = StateContexts.newDefaultInstance();
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).installInto(state);
		env.rawset("pause", new Pause());
		env.rawset("traceOfError", new TraceOfError());
		return CompilerChunkLoader.of(settings, "SuspendedCallersTest")
				.loadTextChunk(new Variable(env), CHUNK, program);
	}

	/** Runs the program, resuming it after each pause, to the error it raises. */
	private Throwable errorOf(String program, CompilerSettings settings) throws Exception {
		LuaFunction main = load(program, settings);
		DirectCallExecutor executor = DirectCallExecutor.newExecutor();
		pauses = 0;
		Continuation continuation = null;
		while (true) {
			try {
				if (continuation == null) {
					executor.call(state, main);
				}
				else {
					executor.resume(continuation);
				}
				throw new AssertionError("no error");
			}
			catch (CallPausedException ex) {
				pauses++;
				continuation = ex.getContinuation();
			}
			catch (CallException ex) {
				return ex;
			}
		}
	}

	private Throwable errorOf(String program) throws Exception {
		return errorOf(program, CompilerSettings.defaultSettings());
	}

	/** The callers as {@code <file>:<line>}: {@code null:-1} for a Java function. */
	private static List<String> places(Throwable error) {
		List<String> result = new ArrayList<>();
		for (StackTraceElement e : SuspendedCallers.of(error)) {
			result.add(e.getFileName() + ":" + e.getLineNumber());
		}
		return result;
	}

	private static final String NESTED = ""
			+ "local function inner()\n"   // 1
			+ "  pause()\n"                // 2
			+ "  error('oops')\n"          // 3
			+ "end\n"                      // 4
			+ "local function middle()\n"  // 5
			+ "  inner()\n"                // 6
			+ "end\n"                      // 7
			+ "middle()\n";                // 8

	@Test
	public void test_an_error_after_a_pause_has_the_callers_that_waited() throws Exception {
		Throwable error = errorOf(NESTED);

		assertThat(pauses).isEqualTo(1);
		assertThat(places(error)).containsExactly(CHUNK + ":6", CHUNK + ":8");
		assertThat(SuspendedCallers.of(error).get(0).getMethodName()).isEqualTo("run");
		assertThat(error.getCause().getMessage()).isEqualTo(CHUNK + ":3: oops");
	}

	@Test
	public void test_with_debug_hooks_the_same() throws Exception {
		Throwable error = errorOf(NESTED, CompilerSettings.defaultSettings().withDebugHooks(true));

		assertThat(places(error)).containsExactly(CHUNK + ":6", CHUNK + ":8");
	}

	@Test
	public void test_without_a_pause_the_java_stack_has_them_all() throws Exception {
		Throwable error = errorOf(NESTED.replace("  pause()\n", "  -- no pause\n"));

		assertThat(pauses).isEqualTo(0);
		assertThat(places(error)).isEmpty();
	}

	@Test
	public void test_a_java_function_that_waited_is_a_caller_without_a_file() throws Exception {
		Throwable error = errorOf(""
				+ "local function f()\n"                   // 1
				+ "  pause()\n"                            // 2
				+ "  error('in gsub')\n"                   // 3
				+ "end\n"                                  // 4
				+ "local s = string.gsub('a', 'a', f)\n"); // 5

		assertThat(places(error)).containsExactly("null:-1", CHUNK + ":5");
		assertThat(SuspendedCallers.of(error).get(0).getMethodName()).isEqualTo("resume");
	}

	@Test
	public void test_an_error_that_pcall_catches_ends_there() throws Exception {
		LuaFunction main = load(""
				+ "local function inner() pause(); error('caught') end\n"
				+ "local ok, msg = pcall(inner)\n"
				+ "return ok, msg\n", CompilerSettings.defaultSettings());
		DirectCallExecutor executor = DirectCallExecutor.newExecutor();
		Object[] result;
		try {
			executor.call(state, main);
			throw new AssertionError("no pause");
		}
		catch (CallPausedException ex) {
			result = executor.resume(ex.getContinuation());
		}

		assertThat(result[0]).isEqualTo(false);
		assertThat(result[1].toString()).isEqualTo(CHUNK + ":1: caught");
	}

	@Test
	public void test_an_error_after_a_yield_has_the_callers_of_the_coroutine() throws Exception {
		Throwable error = errorOf(""
				+ "local co = coroutine.wrap(function()\n"  // 1
				+ "  coroutine.yield()\n"                   // 2
				+ "  error('in co')\n"                      // 3
				+ "end)\n"                                  // 4
				+ "co()\n"                                  // 5
				+ "co()\n");                                // 6

		assertThat(pauses).isEqualTo(0);
		assertThat(places(error)).containsExactly(CHUNK + ":6");
	}

	@Test
	public void test_an_error_raised_again_by_a_wrapped_coroutine_has_the_callers_of_both() throws Exception {
		Throwable error = errorOf(""
				+ "local function inner()\n"                 // 1
				+ "  coroutine.yield()\n"                    // 2
				+ "  error('in co')\n"                       // 3
				+ "end\n"                                    // 4
				+ "local co = coroutine.wrap(function()\n"   // 5
				+ "  inner()\n"                              // 6
				+ "end)\n"                                   // 7
				+ "co()\n"                                   // 8
				+ "co()\n");                                 // 9

		assertThat(places(error)).containsExactly(CHUNK + ":6", CHUNK + ":9");
		assertThat(error.getCause().getMessage()).isEqualTo(CHUNK + ":9: " + CHUNK + ":3: in co");
		assertThat(error.getCause().getCause().getMessage()).isEqualTo(CHUNK + ":3: in co");
	}

	@Test
	public void test_a_function_split_into_segments_has_its_lines() throws Exception {
		StringBuilder program = new StringBuilder();
		program.append("local function inner() pause(); error('late') end\n");  // line 1
		program.append("local t = 0\n");                                       // line 2
		for (int i = 3; i <= 40; i++) {
			program.append("t = t + ").append(i).append("\n");
		}
		program.append("inner()\n");                                           // line 41
		program.append("return t\n");

		Throwable error = errorOf(program.toString(),
				CompilerSettings.defaultSettings().withNodeSizeLimit(20));

		assertThat(places(error)).containsExactly(CHUNK + ":41");
	}

	@Test
	public void test_a_java_stack_trace_of_the_error_shows_them() throws Exception {
		Throwable error = errorOf(NESTED);
		StringWriter out = new StringWriter();
		error.printStackTrace(new PrintWriter(out));

		assertThat(out.toString())
				.contains("Suppressed: " + SuspendedCallers.class.getName())
				.contains(".run(" + CHUNK + ":6)")
				.contains(".run(" + CHUNK + ":8)");
	}

	@Test(timeout = 10000)
	public void test_an_error_passes_many_callers_in_linear_time() throws Exception {
		// issue #123: each caller was added by copying those before it: 4.8 s for 80,000
		// callers, four times as long for twice as many; now well under a second
		String program = ""
				+ "local function f(n)\n"                  // 1
				+ "  if n % 1000 == 0 then pause() end\n"  // 2
				+ "  if n == 0 then error('bottom') end\n" // 3
				+ "  return 1 + f(n - 1)\n"                // 4
				+ "end\n"                                  // 5
				+ "f(160000)\n";                           // 6
		Throwable error = errorOf(program);

		List<String> places = places(error);
		assertThat(pauses).isEqualTo(161);
		assertThat(places).hasSize(160001);
		assertThat(places.get(0)).isEqualTo(CHUNK + ":4");
		assertThat(places.get(159999)).isEqualTo(CHUNK + ":4");
		assertThat(places.get(160000)).isEqualTo(CHUNK + ":6");
		assertThat(error.getCause().getMessage()).isEqualTo(CHUNK + ":3: bottom");
	}

	/**
	 * A protected call of its argument that returns the Java stack trace of the error it takes
	 * after a pause.
	 */
	static class TraceOfError extends AbstractFunction1 implements ProtectedResumable {
		@Override
		public void invoke(ExecutionContext context, Object fn) throws ResolvedControlThrowable {
			try {
				Dispatch.call(context, fn);
			}
			catch (UnresolvedControlThrowable ct) {
				throw ct.resolve(this, null);
			}
			context.getReturnBuffer().setTo();
		}

		@Override
		public void resume(ExecutionContext context, Object suspendedState) {
			context.getReturnBuffer().setTo();
		}

		@Override
		public void resumeError(ExecutionContext context, Object suspendedState, Object error) {
			throw new AssertionError("resumeException expected");
		}

		@Override
		public void resumeException(ExecutionContext context, Object suspendedState, Throwable exception) {
			StringWriter out = new StringWriter();
			exception.printStackTrace(new PrintWriter(out));
			context.getReturnBuffer().setTo(out.toString());
		}
	}

	@Test
	public void test_a_java_stack_trace_shows_them_to_the_protected_call_that_takes_the_error()
			throws Exception {
		String program = ""
				+ "local function inner()\n"         // 1
				+ "  pause()\n"                      // 2
				+ "  error('oops')\n"                // 3
				+ "end\n"                            // 4
				+ "local function middle()\n"        // 5
				+ "  inner()\n"                      // 6
				+ "end\n"                            // 7
				+ "error(traceOfError(middle), 0)\n";  // 8
		Throwable error = errorOf(program);

		assertThat(error.getCause().getMessage())
				.contains("Suppressed: " + SuspendedCallers.class.getName())
				.contains(".run(" + CHUNK + ":6)");
	}

}
