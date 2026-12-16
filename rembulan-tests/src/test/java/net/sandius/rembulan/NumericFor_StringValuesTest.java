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

import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * A numeric for loop counts with integers only if its initial value and its step are integers:
 * a string there gives a float loop, a string as the limit doesn't, as in Lua 5.3 (issue #137).
 * The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class NumericFor_StringValuesTest extends TestBase {

	// the values of a loop with their types, e.g. "float:1.0 float:2.0"
	private static final String LOOP = "local function values(...)\n"
			+ "  local r = {}\n"
			+ "  for _, v in ipairs({...}) do r[#r + 1] = string.format('%s:%s', math.type(v), tostring(v)) end\n"
			+ "  return table.concat(r, ' ')\n"
			+ "end\n"
			+ "local function loop(a, b, c)\n"
			+ "  local r = {}\n"
			+ "  if c == nil then for i = a, b do r[#r + 1] = i end else for i = a, b, c do r[#r + 1] = i end end\n"
			+ "  return values(table.unpack(r))\n"
			+ "end\n";

	@Test
	public void test_literals() throws Exception {
		String program = LOOP
				+ "local t1, t2, t3 = {}, {}, {}\n"
				+ "for i = '1', 2 do t1[#t1 + 1] = i end\n"
				+ "for i = 1, 2, '1' do t2[#t2 + 1] = i end\n"
				+ "for i = 1, '2' do t3[#t3 + 1] = i end\n"
				+ "return values(table.unpack(t1)), values(table.unpack(t2)), values(table.unpack(t3))";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] {
				"float:1.0 float:2.0", "float:1.0 float:2.0", "integer:1 integer:2" });
	}

	@Test
	public void test_values_at_run_time() throws Exception {
		String program = LOOP
				+ "return loop('1', 2), loop(1, 2, '1'), loop(1, '2'), loop('0x10', 17), loop(' 3 ', 3),\n"
				+ "  loop('1.5', 3), loop(3, '1', '-1'), loop(9007199254740992, '9007199254740993')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] {
				"float:1.0 float:2.0", "float:1.0 float:2.0", "integer:1 integer:2",
				"float:16.0 float:17.0", "float:3.0", "float:1.5 float:2.5",
				"float:3.0 float:2.0 float:1.0",
				"integer:9007199254740992 integer:9007199254740993" });
	}

	@Test
	public void test_not_a_number() throws Exception {
		String program = LOOP
				+ "local function m(...) local ok, e = pcall(loop, ...); return (e:gsub('^[^:]*:%d+: ', '')) end\n"
				+ "return m('x', 2), m(1, 2, 'x'), m(1, 'x')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] {
				"'for' initial value must be a number", "'for' step must be a number",
				"'for' limit must be a number" });
	}

}
