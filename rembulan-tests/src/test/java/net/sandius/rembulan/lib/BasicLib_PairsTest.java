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
 * {@code pairs} accepts any value and calls its {@code __pairs} metamethod, as in Lua 5.3
 * (issue #115). The expected values are PUC-Lua 5.3.6's.
 */
public class BasicLib_PairsTest extends TestBase {

	private static final String ONE = "function(v)\n"
			+ "  return function(_, k) if not k then return 1, v end end, v, nil\n"
			+ "end\n";

	@Test
	public void test_pairs_metamethod_of_a_userdata() throws Exception {
		String program = "getmetatable(io.stdout).__pairs = " + ONE
				+ "local r = {}\n"
				+ "for k, v in pairs(io.stdout) do r[#r + 1] = k .. '=' .. io.type(v) end\n"
				+ "return table.concat(r, ' ')";
		assertThat(run(program)).containsExactly("1=file");
	}

	@Test
	public void test_pairs_metamethod_of_strings() throws Exception {
		String program = "getmetatable('').__pairs = " + ONE
				+ "local r = {}\n"
				+ "for k, v in pairs('abc') do r[#r + 1] = k .. '=' .. v end\n"
				+ "return table.concat(r, ' ')";
		assertThat(run(program)).containsExactly("1=abc");
	}

	@Test
	public void test_returns_next_value_and_nil() throws Exception {
		String program = "local f, s, k = pairs(5)\n"
				+ "return f == next, s, k, select('#', pairs(5))";
		assertThat(run(program)).containsExactly(true, 5L, null, 3L);
	}

	@Test
	public void test_errors() throws Exception {
		String program = "local function e(f, ...) local ok, m = pcall(f, ...) return m end\n"
				+ "return e(pairs),\n"
				+ "  e(function()\n"
				+ "    for k in pairs('abc') do end\n"
				+ "  end)";
		Object[] result = run(program);
		assertThat(result).hasSize(2);
		assertThat(result[0]).isEqualTo("bad argument #1 to 'pairs' (value expected)");
		// the iteration fails in next, which PUC-Lua names 'for iterator' here
		assertThat((String) result[1]).startsWith("LuaProgramChunk:4: bad argument #1 to ")
				.endsWith(" (table expected, got string)");
	}

}
