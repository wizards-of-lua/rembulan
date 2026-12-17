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
 * {@code string.unpack} returns at most a million values, its position included, and
 * {@code string.byte} a million, with the error messages of Lua 5.3 beyond (issue #165). Lua's
 * limit depends on the size of its stack in use (about a million values); the messages are
 * PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class StringLib_ResultLimitTest extends TestBase {

	@Test
	public void test_unpack_returns_at_most_a_million_values() throws Exception {
		Object[] actual = run("local s = string.rep('\\1', 1000000)\n"
				+ "local f = string.rep('b', 999999)\n"
				+ "local n = select('#', string.unpack(f, s))\n"
				+ "local ok, e = pcall(string.unpack, f .. 'b', s)\n"
				+ "local ok2, e2 = pcall(string.unpack, f .. ' ', s)\n"
				+ "return n, ok, e, ok2, e2");
		assertThat(actual).isEqualTo(new Object[] { 1000000L, false, "stack overflow", false, "stack overflow" });
	}

	@Test
	public void test_byte_returns_at_most_a_million_values() throws Exception {
		Object[] actual = run("local s = string.rep('a', 1000001)\n"
				+ "local n = select('#', string.byte(s, 2, -1))\n"
				+ "local ok, e = pcall(string.byte, s, 1, -1)\n"
				+ "return n, ok, e");
		assertThat(actual).isEqualTo(new Object[] { 1000000L, false, "stack overflow (string slice too long)" });
	}

}
