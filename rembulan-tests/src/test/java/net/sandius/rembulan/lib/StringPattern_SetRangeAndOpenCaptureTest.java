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
 * Patterns as Lua 5.3 for a range in a set that ends in {@code %} (the set ends where Lua finds
 * its end, and its elements are read as Lua reads them), and for an unfinished capture, which is
 * an error only when its value is used: as a result, or by the replacement (issue #166). The
 * expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class StringPattern_SetRangeAndOpenCaptureTest extends TestBase {

	private static final String FIND = "local function find(s, p)\n"
			+ "  local i, j = string.find(s, p)\n"
			+ "  return tostring(i) .. ' ' .. tostring(j)\n"
			+ "end\n";

	private static final String FAILURE = "local function failure(ok, e)\n"
			+ "  return tostring(ok) .. ' ' .. tostring(e)\n"
			+ "end\n";

	@Test
	public void test_a_range_that_ends_in_percent() throws Exception {
		Object[] actual = run(FIND + "return find(']', '[a-%%]'), find('a', '[a-%%]'), find('%', '[a-%%]'),\n"
				+ "  find(']', '[!-%]]'), find('#]', '[!-%]]'), find('#x', '[!-%]x]'), find('x', '[!-%]x]'),\n"
				+ "  find(']', '%f[a-%%]'), find('b', '[^a-%%]')");
		assertThat(actual).isEqualTo(new Object[] { "1 1", "nil nil", "nil nil",
				"1 1", "1 1", "1 1", "1 1",
				"1 0", "1 1" });
	}

	@Test
	public void test_an_unfinished_capture_the_replacement_does_not_use() throws Exception {
		Object[] actual = run("local t = {}\n"
				+ "local function add(s, n) t[#t + 1] = s .. ' ' .. n end\n"
				+ "add(string.gsub('abc', '(', 'x'))\n"
				+ "add(string.gsub('abc', 'a(', '%0'))\n"
				+ "add(string.gsub('abc', '%w(', '<%0>'))\n"
				+ "add(string.gsub('abc', '(a)(b', '%1'))\n"
				+ "add(string.gsub('abc', '(a)(b', {a = 'T'}))\n"
				+ "add(string.gsub('abc', '(', 'x', 0))\n"
				+ "return table.concat(t, '\\n'), string.find('', '(.')");
		assertThat(actual).isEqualTo(new Object[] { "xaxbxcx 4\n"
				+ "abc 1\n"
				+ "<a><b><c> 3\n"
				+ "ac 1\n"
				+ "Tc 1\n"
				+ "abc 0", null });
	}

	@Test
	public void test_an_unfinished_capture_that_is_used() throws Exception {
		Object[] actual = run(FAILURE + "return failure(pcall(string.gsub, 'abc', '(', '%1')),\n"
				+ "  failure(pcall(string.gsub, 'abc', '(', {})),\n"
				+ "  failure(pcall(string.gsub, 'abc', '(', print)),\n"
				+ "  failure(pcall(string.gsub, 'abc', '(a)(b', '%2')),\n"
				+ "  failure(pcall(string.gsub, 'abc', '((a)', {})),\n"
				+ "  failure(pcall(string.find, 'abc', '()(')),\n"
				+ "  failure(pcall(string.match, 'abc', 'b(')),\n"
				+ "  failure(pcall(string.gmatch('abc', '(')))");
		String error = "false unfinished capture";
		assertThat(actual).isEqualTo(new Object[] { error, error, error, error, error, error, error, error });
	}

}
