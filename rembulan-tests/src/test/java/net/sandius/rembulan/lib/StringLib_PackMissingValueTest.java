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
 * {@code string.pack} reports a missing value as nil, as Lua 5.3 does (issue #112). The expected
 * messages are PUC-Lua 5.3.6's.
 */
public class StringLib_PackMissingValueTest extends TestBase {

	@Test
	public void test_missing_values() throws Exception {
		String program = "local function errorOf(f)\n"
				+ "  local ok, msg = pcall(f)\n"
				+ "  assert(not ok, 'no error')\n"
				+ "  return msg\n"
				+ "end\n"
				+ "return table.concat({\n"
				+ "  errorOf(function() local r = string.pack('i') return r end),\n"
				+ "  errorOf(function() local r = string.pack('ii', 1) return r end),\n"
				+ "  errorOf(function() local r = string.pack('c9000ii', ('x'):rep(9000), 1) return r end),\n"
				+ "  errorOf(function() local r = string.pack('Bf') return r end),\n"
				+ "  errorOf(function() local r = string.pack('s1z', 'a') return r end),\n"
				+ "  errorOf(function() local r = string.pack('c2') return r end),\n"
				+ "  errorOf(function() local r = string.pack('i', nil) return r end),\n"
				+ "  errorOf(function() local r = string.pack() return r end),\n"
				+ "}, '\\n')";
		assertThat(run(program)).containsExactly(String.join("\n",
				"LuaProgramChunk:7: bad argument #2 to 'pack' (number expected, got nil)",
				"LuaProgramChunk:8: bad argument #3 to 'pack' (number expected, got nil)",
				"LuaProgramChunk:9: bad argument #4 to 'pack' (number expected, got nil)",
				"LuaProgramChunk:10: bad argument #2 to 'pack' (number expected, got nil)",
				"LuaProgramChunk:11: bad argument #3 to 'pack' (string expected, got nil)",
				"LuaProgramChunk:12: bad argument #2 to 'pack' (string expected, got nil)",
				"LuaProgramChunk:13: bad argument #2 to 'pack' (number expected, got nil)",
				// the format is checked before Lua puts the nil after the arguments
				"LuaProgramChunk:14: bad argument #1 to 'pack' (string expected, got no value)"));
	}

}
