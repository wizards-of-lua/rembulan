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
import net.sandius.rembulan.exec.DirectCallExecutor;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.testenv.TestBase;
import org.junit.Assume;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

/**
 * The error messages of {@code loadfile}, {@code dofile}, {@code io.read}, {@code io.write},
 * {@code io.flush} and {@code table.concat} are those of Lua 5.3 (issue #102). The expected
 * messages are PUC-Lua 5.3.6's on Linux.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class LibErrorMessageTest extends TestBase {

	private static boolean isWindows() {
		return File.separatorChar == '\\';
	}

	/** Runs the program with a chunk loader, which loadfile and dofile need. */
	private Object[] runWithLoader(String program, Object... args) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		Table env = StandardLibrary.in(RuntimeEnvironments.system())
				.withLoader(CompilerChunkLoader.of("LibErrorMessageTest_load"))
				.installInto(state);
		LuaFunction main = CompilerChunkLoader.of("LibErrorMessageTest")
				.loadTextChunk(new Variable(env), "LuaProgramChunk", program);
		return DirectCallExecutor.newExecutor().call(state, main, args);
	}

	@Test
	public void test_loadfile_and_dofile_of_a_missing_file() throws Exception {
		Path path = createTempFilename();
		String program = "local name = ...\n"
				+ "local f, e = loadfile(name)\n"
				+ "local ok, e2 = pcall(function() local r = dofile(name) return r end)\n"
				+ "return f, e, e2";
		String message = "cannot open " + path + ": No such file or directory";
		assertThat(runWithLoader(program, path.toString())).containsExactly(null, message, message);
	}

	@Test
	public void test_loadfile_without_permission() throws Exception {
		Assume.assumeFalse(isWindows());
		Path path = createTempFile("return 1");
		Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("---------"));
		Assume.assumeFalse(Files.isReadable(path)); // e.g. root can read it anyway
		assertThat(runWithLoader("local f, e = loadfile(...) return f, e", path.toString()))
				.containsExactly(null, "cannot open " + path + ": Permission denied");
	}

	@Test
	public void test_loadfile_of_a_directory() throws Exception {
		Assume.assumeFalse(isWindows());
		Path dir = Files.createDirectory(createTempFilename());
		assertThat(runWithLoader("local f, e = loadfile(...) return f, e", dir.toString()))
				.containsExactly(null, "cannot read " + dir + ": Is a directory");
	}

	@Test
	public void test_loadfile_of_a_text_chunk_in_binary_mode() throws Exception {
		Path path = createTempFile("return 1");
		assertThat(runWithLoader("local f, e = loadfile(..., 'b') return f, e", path.toString()))
				.containsExactly(null, "attempt to load a text chunk (mode is 'b')");
	}

	@Test
	public void test_read_write_and_flush_with_a_closed_default_file() throws Exception {
		String program = "local f = io.tmpfile()\n"
				+ "io.input(f)\n"
				+ "io.output(f)\n"
				+ "f:close()\n"
				+ "local function errorOf(g)\n"
				+ "  local ok, e = pcall(g)\n"
				+ "  return e\n"
				+ "end\n"
				+ "return errorOf(function() local r = io.read() return r end),\n"
				+ "  errorOf(function() local r = io.write('x') return r end),\n"
				+ "  errorOf(function() local r = io.flush() return r end)";
		assertThat(run(program)).containsExactly(
				"LuaProgramChunk:9: standard input file is closed",
				"LuaProgramChunk:10: standard output file is closed",
				"LuaProgramChunk:11: standard output file is closed");
	}

	@Test
	public void test_bad_arguments_of_read_and_write() throws Exception {
		String program = "local f = io.tmpfile()\n"
				+ "f:write('line\\n'):seek('set')\n"
				+ "io.input(f)\n"
				+ "io.output(f)\n"
				+ "local function errorOf(g)\n"
				+ "  local ok, e = pcall(g)\n"
				+ "  return e\n"
				+ "end\n"
				+ "return errorOf(function() local r = io.read('l', 'x') return r end),\n"
				+ "  errorOf(function() local r = io.write('a', {}) return r end)";
		assertThat(run(program)).containsExactly(
				"LuaProgramChunk:9: bad argument #2 to 'read' (invalid format)",
				"LuaProgramChunk:10: bad argument #2 to 'write' (string expected, got table)");
	}

	@Test
	public void test_concat_with_index_metamethod() throws Exception {
		String program = "local function concat(bad, value)\n"
				+ "  local t = setmetatable({}, {__index = function(_, k)\n"
				+ "    if k == bad then return value end\n"
				+ "    return 'x'\n"
				+ "  end})\n"
				+ "  local ok, e = pcall(table.concat, t, ',', 1, 4)\n"
				+ "  return e\n"
				+ "end\n"
				+ "return concat(1, true), concat(2, {}), concat(4, false)";
		assertThat(run(program)).containsExactly(
				"invalid value (boolean) at index 1 in table for 'concat'",
				"invalid value (table) at index 2 in table for 'concat'",
				"invalid value (boolean) at index 4 in table for 'concat'");
	}

}
