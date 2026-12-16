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
 * string.sub with positions beyond 32 bits, as in Lua 5.3 (issue #132): positions beyond the string
 * are clipped to it. The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class StringLib_SubLargePositionTest extends TestBase {

	@Test
	public void test_a_start_beyond_the_end_gives_the_empty_string() throws Exception {
		String program = "local s = 'hello'\n"
				+ "return s:sub(2^32 + 2), s:sub(math.maxinteger), s:sub(2^31, 2^31 + 1), "
				+ "s:sub(math.maxinteger - 1, math.maxinteger)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "", "", "", "" });
	}

	@Test
	public void test_an_end_beyond_the_end_is_the_end() throws Exception {
		String program = "local s = 'hello'\n"
				+ "return s:sub(1, 2^32 + 2), s:sub(2, math.maxinteger), s:sub(-2^32, 2^32)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "hello", "ello", "hello" });
	}

	@Test
	public void test_a_start_before_the_beginning_is_the_beginning() throws Exception {
		String program = "local s = 'hello'\n"
				+ "return s:sub(math.mininteger), s:sub(-2^32), ('x'):sub(-math.maxinteger)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "hello", "hello", "x" });
	}

	@Test
	public void test_an_end_before_the_beginning_gives_the_empty_string() throws Exception {
		String program = "local s = 'hello'\n"
				+ "return s:sub(math.mininteger, -2^32), s:sub(1, math.mininteger), s:sub(1, -2^32 - 1)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "", "", "" });
	}

}
