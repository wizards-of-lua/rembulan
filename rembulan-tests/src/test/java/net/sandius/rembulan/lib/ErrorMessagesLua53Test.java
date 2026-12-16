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

import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * string.format accepts up to five flags, repeated or not, and the error messages of
 * string.format, coroutine.resume and status, io.read and rawset are those of Lua 5.3
 * (issue #135). The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class ErrorMessagesLua53Test extends TestBase {

	// the result or the error message of string.format
	private static final String FORMAT = "local function f(...) local ok, e = pcall(string.format, ...); return e end\n";

	// the error message of a call, without the position
	private static final String MESSAGE = "local function m(f) local ok, e = pcall(f); return (e:gsub('^[^:]*:%d+: ', '')) end\n";

	@Test
	public void test_format_flags() throws Exception {
		String program = FORMAT
				+ "return f('%--d', 1), f('%-----d', 1), f('%00005d', 1), f('%------d', 1), f('%-+ #0-d', 1),\n"
				+ "  f('%------', 1), f('%100d', 1), f('%1.100f', 1)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "1", "1", "00001",
				"invalid format (repeated flags)", "invalid format (repeated flags)",
				"invalid format (repeated flags)",
				"invalid format (width or precision too long)",
				"invalid format (width or precision too long)" });
	}

	@Test
	public void test_format_invalid_option() throws Exception {
		String program = FORMAT
				+ "return f('%$', 1), f('%~', 1), f('%\\xc3', 1), f('%\\x7f', 1), f('%\\t', 1), f('%-----', 1)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] {
				"invalid option '%$' to 'format'",
				"invalid option '%~' to 'format'",
				"invalid option '%<\\195>' to 'format'",
				"invalid option '%<\\127>' to 'format'",
				"invalid option '%<\\9>' to 'format'",
				"invalid option '%<\\0>' to 'format'" });
	}

	@Test
	public void test_coroutine_and_io_read() throws Exception {
		String program = MESSAGE
				+ "return m(function() return coroutine.status(5) end),\n"
				+ "  m(function() return coroutine.resume(5) end),\n"
				+ "  m(function() return coroutine.status() end),\n"
				+ "  m(function() return io.read(nil) end),\n"
				+ "  m(function() return io.read({}) end),\n"
				+ "  m(function() return io.read('x') end),\n"
				+ "  m(function() return io.stdin:read(io.stdout) end)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] {
				"bad argument #1 to 'status' (thread expected)",
				"bad argument #1 to 'resume' (thread expected)",
				"bad argument #1 to 'status' (thread expected)",
				"bad argument #1 to 'read' (string expected, got nil)",
				"bad argument #1 to 'read' (string expected, got table)",
				"bad argument #1 to 'read' (invalid format)",
				"bad argument #1 to 'read' (string expected, got FILE*)" });
	}

	@Test
	public void test_rawset_key() throws Exception {
		String program = "local ok1, e1 = pcall(function() return rawset({}, 0/0, 1) end)\n"
				+ "local ok2, e2 = pcall(function() return rawset({}, nil, 1) end)\n"
				+ "local ok3, e3 = pcall(function() local t = {}; t[0/0] = 1 end)\n"
				+ "return e1, e2, e3:find(':%d+: table index is NaN$') ~= nil";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "table index is NaN", "table index is nil", true });
	}

}
