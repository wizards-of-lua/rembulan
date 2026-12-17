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
 * A generic for adjusts its expression list to the function, the state and the control value
 * as {@code local f, s, ctl = explist} does: a call or {@code ...} at the end gives the values
 * after the expressions before it (issue #140). The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class IRTranslatorTransformer_GenericForTest extends TestBase {

	private static final String SHOW = "local log = {}\n"
			+ "local function show(s, c) log[#log + 1] = tostring(s) .. ',' .. tostring(c) end\n";

	@Test
	public void test_next_with_a_call_for_the_state() throws Exception {
		String program = "local function items() return {a = 1} end\n"
				+ "local r = {}\n"
				+ "for k, v in next, items() do r[#r + 1] = k .. '=' .. v end\n"
				+ "return table.concat(r, ' ')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "a=1" });
	}

	@Test
	public void test_one_expression_before_a_call() throws Exception {
		String program = SHOW
				+ "local function two() return 's', 1, 'extra' end\n"
				+ "for _ in show, two() do end\n"
				+ "return log[1]";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "s,1" });
	}

	@Test
	public void test_two_expressions_before_a_call() throws Exception {
		String program = SHOW
				+ "local function one() return 1, 2 end\n"
				+ "for _ in show, 'x', one() do end\n"
				+ "return log[1]";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "x,1" });
	}

	@Test
	public void test_three_expressions_before_a_call() throws Exception {
		String program = SHOW
				+ "local function one() return 1, 2 end\n"
				+ "for _ in show, 'a', 'b', one() do end\n"
				+ "return log[1]";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "a,b" });
	}

	@Test
	public void test_varargs_at_the_end() throws Exception {
		String program = SHOW
				+ "local function va(...)\n"
				+ "  for _ in show, ... do end\n"
				+ "  for _ in show, 'y', ... do end\n"
				+ "end\n"
				+ "va('v1', 'v2', 'v3')\n"
				+ "return log[1], log[2]";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "v1,v2", "y,v1" });
	}

}
