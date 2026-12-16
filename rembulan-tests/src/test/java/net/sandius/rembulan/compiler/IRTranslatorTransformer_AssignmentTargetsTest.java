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

package net.sandius.rembulan.compiler;

import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * An assignment evaluates the tables and keys of all its targets before any store, as in Lua 5.3
 * (issue #93), and before the values. The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class IRTranslatorTransformer_AssignmentTargetsTest extends TestBase {

	@Test
	public void test_a_table_assigned_in_the_same_statement() throws Exception {
		String program = "local a, i, j, b\n"
				+ "a = {'a', 'b'}; i = 1; j = 2; b = a\n"
				+ "i, a[i], a, j, a[j], a[i+j] = j, i, i, b, j, i\n"
				+ "return i, b[1], a, j == b, b[2], b[3]";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 2L, 1L, 1L, true, 2L, 1L });
	}

	@Test
	public void test_a_table_assigned_in_the_same_statement_as_upvalues() throws Exception {
		String program = "local a, i, j, b\n"
				+ "a = {'a', 'b'}; i = 1; j = 2; b = a\n"
				+ "local function foo() i, a[i], a, j, a[j], a[i+j] = j, i, i, b, j, i end\n"
				+ "foo()\n"
				+ "return i, b[1], a, j == b, b[2], b[3]";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 2L, 1L, 1L, true, 2L, 1L });
	}

	@Test
	public void test_a_key_assigned_in_the_same_statement() throws Exception {
		String program = "local t, u = {}, {}\n"
				+ "x = 5\n"
				+ "x, t[x] = 1, 2\n"
				+ ";(function(a) u[a], a = 10, 20 end)(1)\n"
				+ "local o = {}\n"
				+ "o.p, o = 1, 2\n"
				+ "return x, t[5], t[1], u[1], u[20], o";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 1L, 2L, null, 10L, null, 2L });
	}

	@Test
	public void test_the_targets_before_the_values() throws Exception {
		String program = "local log = {}\n"
				+ "local function f(x) log[#log + 1] = x; return x end\n"
				+ "local t = {}\n"
				+ "t[f('k1')], t[f('k2')] = f('v1'), f('v2')\n"
				+ "t[f('k')] = f('v')\n"
				+ "return table.concat(log, ' '), t.k1, t.k2, t.k";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "k1 k2 v1 v2 k v", "v1", "v2", "v" });
	}

}
