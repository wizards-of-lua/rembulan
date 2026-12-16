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
import org.junit.Test;

/**
 * {@code ipairs} accepts any value, and its iterator indexes it as {@code t[i]} does, as in
 * Lua 5.3 (issue #110). The expected values are PUC-Lua 5.3.6's.
 */
public class BasicLib_IPairsTest extends TestBase {

	@Test
	public void test_values_without_elements() throws Exception {
		String program = "local n = 0\n"
				+ "for i, c in ipairs('abc') do n = n + 1 end\n"
				+ "for i, f in ipairs(io.stdout) do n = n + 1 end\n"
				+ "return n";
		assertThat(run(program)).containsExactly(0L);
	}

	@Test
	public void test_index_metamethod_of_strings() throws Exception {
		String program = "local mt = getmetatable('')\n"
				+ "mt.__index = function(s, i)\n"
				+ "  if type(i) == 'number' and i <= #s then return s:sub(i, i) end\n"
				+ "  return string[i]\n"
				+ "end\n"
				+ "local r = {}\n"
				+ "for i, c in ipairs('xyz') do r[#r + 1] = i .. '=' .. c end\n"
				+ "mt.__index = string\n"
				+ "return table.concat(r, ' ')";
		assertThat(run(program)).containsExactly("1=x 2=y 3=z");
	}

	@Test
	public void test_returns_iterator_value_and_zero() throws Exception {
		String program = "local f, s, i = ipairs(nil)\n"
				+ "return type(f), s, i, select('#', ipairs(nil))";
		assertThat(run(program)).containsExactly("function", null, 0L, 3L);
	}

	@Test
	public void test_errors() throws Exception {
		String program = "local function e(f, ...) local ok, m = pcall(f, ...) return m end\n"
				+ "local iter = ipairs({})\n"
				+ "return e(ipairs),\n"
				+ "  e(function() for i in ipairs(5) do end end),\n"
				+ "  e(function() for i in ipairs(true) do end end),\n"
				+ "  e(iter),\n"
				+ "  select(2, pcall(iter, 'abc', 0))";
		Object[] result = run(program);
		assertThat(result).hasSize(5);
		assertThat(result[0]).isEqualTo("bad argument #1 to 'ipairs' (value expected)");
		assertThat(result[1]).isEqualTo("attempt to index a number value");
		assertThat(result[2]).isEqualTo("attempt to index a boolean value");
		// PUC-Lua names the iterator '?' here
		assertThat((String) result[3]).startsWith("bad argument #2 to ")
				.endsWith(" (number expected, got no value)");
		assertThat(result[4]).isNull();
	}

}
