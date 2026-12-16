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

package net.sandius.rembulan;

import net.sandius.rembulan.compiler.CompilerChunkLoader;
import net.sandius.rembulan.env.RuntimeEnvironments;
import net.sandius.rembulan.exec.DirectCallExecutor;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.lib.StandardLibrary;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The files of the official test suite of Lua 5.3.4 (in {@code lua-5.3.4-tests/}) run to their
 * end, as {@code all.lua} runs them with {@code _port} and {@code _soft} set. The lines that check
 * what Rembulan does differently are blanked out, each with its reason; {@code collectgarbage}
 * does nothing.
 *
 * <p>Not run: {@code all.lua}, {@code api.lua}, {@code code.lua} and {@code main.lua} (they need
 * the C test library or the {@code lua} program), {@code big.lua} (it tests nothing with
 * {@code _soft}), {@code db.lua} (the debug library), {@code gc.lua} (the garbage collector), and
 * {@code errors.lua} and {@code literals.lua} (mostly the messages of #52 and #54).</p>
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class LuaTestSuiteTest extends TestBase {

	private static final String PRELUDE = "_port = true\n"
			+ "_soft = true\n"
			+ "function collectgarbage(opt)\n"
			+ "  if opt == 'count' then return 0, 0 end\n"
			+ "  if opt == 'isrunning' then return true end\n"
			+ "  return 0\n"
			+ "end\n";

	/** Lines blanked out: the file name to its ranges of lines. */
	private static final Map<String, List<int[]>> SKIPPED = new HashMap<>();

	private static void skip(String file, int first, int last) {
		List<int[]> ranges = SKIPPED.get(file);
		if (ranges == null) {
			ranges = new ArrayList<>();
			SKIPPED.put(file, ranges);
		}
		ranges.add(new int[] { first, last });
	}

	static {
		skip("calls.lua", 240, 240);  // debug.getinfo: the source is "=" and the chunk name
		skip("calls.lua", 257, 265);  // string.dump
		skip("calls.lua", 269, 270);  // messages of syntax errors (#52)
		skip("calls.lua", 283, 287);  // string.dump
		skip("calls.lua", 307, 346);  // string.dump
		skip("calls.lua", 365, 398);  // string.dump
		skip("closure.lua", 29, 32);  // no weak tables
		skip("closure.lua", 48, 48);  // equal closures are not reused
		skip("closure.lua", 229, 229);  // debug.upvalueid: Java functions have no upvalues
		skip("constructs.lua", 226, 226);  // debug.getinfo: no function names
		skip("constructs.lua", 303, 304);  // messages of syntax errors (#52)
		skip("coroutine.lua", 124, 132);  // library functions can yield
		skip("coroutine.lua", 164, 177);  // library functions can yield
		skip("coroutine.lua", 238, 238);  // no weak tables
		skip("files.lua", 239, 239);  // io.lines takes more than 250 formats
		skip("files.lua", 463, 468);  // string.dump
		skip("files.lua", 471, 479);  // string.dump
		skip("files.lua", 482, 488);  // string.dump
		skip("files.lua", 584, 584);  // setvbuf: a file opened with io.open writes at once
		skip("files.lua", 598, 600);  // setvbuf: a file opened with io.open writes at once
		skip("math.lua", 280, 280);  // variable names in error messages (#54)
		skip("math.lua", 437, 437);  // tonumber with a base takes "\0" for a space (#116)
	}

	/** Runs the file and returns what it printed. */
	private String runFile(String file) throws Exception {
		byte[] text = blanked(Files.readAllBytes(Paths.get(
				getClass().getResource("/lua-5.3.4-tests/" + file).toURI())), SKIPPED.get(file));

		ByteArrayOutputStream output = captureOutput();
		StateContext state = StateContexts.newDefaultInstance();
		CompilerChunkLoader loader = CompilerChunkLoader.of("LuaTestSuite");
		try (StandardLibrary.Installation lib = StandardLibrary.in(
				RuntimeEnvironments.system(System.in, getOut(), System.err))
				.withLoader(loader).withDebug(true).install(state)) {
			Variable env = new Variable(lib.globals());
			DirectCallExecutor executor = DirectCallExecutor.newExecutor();
			executor.call(state, loader.loadTextChunk(env, "prelude", PRELUDE));
			LuaFunction main = loader.loadTextChunk(env, file, ByteString.copyOf(text));
			executor.call(state, main);
		}
		return getString(output);
	}

	/** The text with the lines of the ranges made empty, so that the other lines keep their numbers. */
	private static byte[] blanked(byte[] text, List<int[]> ranges) {
		if (ranges == null) {
			return text;
		}
		ByteArrayOutputStream result = new ByteArrayOutputStream(text.length);
		int line = 1;
		for (byte b : text) {
			if (b == '\n') {
				line++;
				result.write(b);
			}
			else if (!isSkipped(line, ranges)) {
				result.write(b);
			}
		}
		return result.toByteArray();
	}

	private static boolean isSkipped(int line, List<int[]> ranges) {
		for (int[] range : ranges) {
			if (line >= range[0] && line <= range[1]) {
				return true;
			}
		}
		return false;
	}

	@Test
	public void test_attrib_lua() throws Exception {
		assertThat(runFile("attrib.lua")).endsWith("OK\n");
	}

	@Test
	public void test_bitwise_lua() throws Exception {
		assertThat(runFile("bitwise.lua")).endsWith("OK\n");
	}

	@Test
	public void test_calls_lua() throws Exception {
		assertThat(runFile("calls.lua")).endsWith("OK\n");
	}

	@Test
	public void test_closure_lua() throws Exception {
		assertThat(runFile("closure.lua")).endsWith("OK\n");
	}

	@Test
	public void test_constructs_lua() throws Exception {
		assertThat(runFile("constructs.lua")).endsWith("OK\n");
	}

	@Test
	public void test_coroutine_lua() throws Exception {
		// it returns early without the C test library, as in Lua
		assertThat(runFile("coroutine.lua"))
				.endsWith(" >>> testC not active: skipping coroutine API tests <<<\n\n");
	}

	@Test
	public void test_events_lua() throws Exception {
		assertThat(runFile("events.lua")).endsWith("OK\n");
	}

	@Test
	public void test_files_lua() throws Exception {
		assertThat(runFile("files.lua"))
				.containsPattern("\ntest done on \\d\\d/\\d\\d/\\d+, at \\d\\d:\\d\\d:\\d\\d\nLua 5.3\n$");
	}

	@Test
	public void test_goto_lua() throws Exception {
		assertThat(runFile("goto.lua")).endsWith("OK\n");
	}

	@Test
	public void test_locals_lua() throws Exception {
		assertThat(runFile("locals.lua")).endsWith("OK\n");
	}

	@Test
	public void test_math_lua() throws Exception {
		assertThat(runFile("math.lua")).endsWith("OK\n");
	}

	@Test
	public void test_nextvar_lua() throws Exception {
		assertThat(runFile("nextvar.lua")).endsWith("OK\n");
	}

	@Test
	public void test_pm_lua() throws Exception {
		assertThat(runFile("pm.lua")).endsWith("OK\n");
	}

	@Test
	public void test_sort_lua() throws Exception {
		assertThat(runFile("sort.lua")).endsWith("OK\n");
	}

	@Test
	public void test_strings_lua() throws Exception {
		assertThat(runFile("strings.lua")).endsWith("OK\n");
	}

	@Test
	public void test_tpack_lua() throws Exception {
		assertThat(runFile("tpack.lua")).endsWith("OK\n");
	}

	@Test
	public void test_utf8_lua() throws Exception {
		assertThat(runFile("utf8.lua")).endsWith("ok\n");
	}

	@Test
	public void test_vararg_lua() throws Exception {
		assertThat(runFile("vararg.lua")).endsWith("OK\n");
	}

	@Test
	public void test_verybig_lua() throws Exception {
		// it returns early with _soft, as in Lua
		assertThat(runFile("verybig.lua")).endsWith("testing RK\n");
	}

}
