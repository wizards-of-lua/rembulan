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
 * The {@code __name} of a metatable names its values in {@code tostring} and in the messages of
 * runtime errors, and {@code __tostring} must return a string or a number, as in Lua 5.3
 * (issue #100). The expected values are PUC-Lua 5.3.6's but for the names of variables in the
 * messages ({@code (upvalue 'x')}, issue #54).
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class BasicLib_NameTest extends TestBase {

	/** The message of the error of {@code f}, without its position. */
	private static final String ERROR = "local function err(f)\n"
			+ "  local ok, e = pcall(f)\n"
			+ "  return (string.gsub(e, '^[^:]*:%d+: ', ''))\n"
			+ "end\n"
			+ "local x = setmetatable({}, {__name = 'My Type'})\n";

	@Test
	public void test_tostring() throws Exception {
		String program = ERROR + "local n = setmetatable({}, {__name = 42})\n"
				+ "return tostring(x):match('^My Type: 0x%x+$') ~= nil,\n"
				+ "  string.format('%s', x):match('^My Type: 0x%x+$') ~= nil,\n"
				+ "  tostring(n):match('^table: 0x%x+$') ~= nil";
		assertThat(run(program)).isEqualTo(new Object[] { true, true, true });
	}

	@Test
	public void test_runtime_errors() throws Exception {
		String program = ERROR + "local t = {}\n"
				+ "t[1] = err(function() local b = x < x end)\n"
				+ "t[2] = err(function() local b = x < io.stdin end)\n"
				+ "t[3] = err(function() local b = x + 1 end)\n"
				+ "t[4] = err(function() local b = -x end)\n"
				+ "t[5] = err(function() local b = 1 & x end)\n"
				+ "t[6] = err(function() local b = x .. 's' end)\n"
				+ "t[7] = err(function() local b = x() end)\n"
				+ "t[8] = err(function() local b = #io.stdin end)\n"
				+ "t[9] = err(function() local u = io.stdin; u.x = 1 end)\n"
				+ "return table.concat(t, '\\n')";
		assertThat(String.valueOf(run(program)[0])).isEqualTo("attempt to compare two My Type values\n"
				+ "attempt to compare My Type with FILE*\n"
				+ "attempt to perform arithmetic on a My Type value\n"
				+ "attempt to perform arithmetic on a My Type value\n"
				+ "attempt to perform bitwise operation on a My Type value\n"
				+ "attempt to concatenate a My Type value\n"
				+ "attempt to call a My Type value\n"
				+ "attempt to get length of a FILE* value\n"
				+ "attempt to index a FILE* value");
	}

	@Test
	public void test_tostring_metamethod_must_return_a_string() throws Exception {
		String program = ERROR + "local y = setmetatable({}, {__tostring = function() return {} end})\n"
				+ "local z = setmetatable({}, {__tostring = function() return 42 end})\n"
				+ "return err(function() return tostring(y) end),\n"
				+ "  err(function() return string.format('%s', y) end), err(function() print(y) end),\n"
				+ "  type(tostring(z)), tostring(z), string.format('%s|', z)";
		String m = "'__tostring' must return a string";
		assertThat(run(program)).isEqualTo(new Object[] { m, m, m, "string", "42", "42|" });
	}

}
