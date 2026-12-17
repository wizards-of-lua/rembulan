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
 * A table constructor evaluates its fields in the order they are written; it stores a keyed
 * field at once and the positional ones in groups of 50, as PUC-Lua 5.3 does (issue #144). The
 * expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class IRTranslatorTransformer_TableConstructorTest extends TestBase {

	private static final String LOG = "local log = {}\n"
			+ "local function f(x) log[#log + 1] = tostring(x) return x end\n"
			+ "local function many(...) log[#log + 1] = 'many' return ... end\n";

	private static String as(int n) {
		StringBuilder bld = new StringBuilder();
		for (int i = 0; i < n; i++) {
			bld.append("'a', ");
		}
		return bld.toString();
	}

	@Test
	public void test_fields_are_evaluated_in_order() throws Exception {
		String program = LOG
				+ "local t = {f(1), k = f(2), f(3), [f(4)] = f(5)}\n"
				+ "return table.concat(log, ' '), t[1], t.k, t[2], t[4]";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "1 2 3 4 5", 1L, 2L, 3L, 5L });
	}

	@Test
	public void test_a_multi_value_call_at_the_end_comes_last() throws Exception {
		String program = LOG
				+ "local t = {f(1), k = f(2), many(3, 4, 5)}\n"
				+ "return table.concat(log, ' '), t[1], t.k, t[2], t[3], t[4]";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "1 2 many", 1L, 2L, 3L, 4L, 5L });
	}

	@Test
	public void test_a_multi_value_call_before_a_field_gives_one_value() throws Exception {
		String program = LOG
				+ "local t = {many(1, 2), k = f(3), f(4)}\n"
				+ "return table.concat(log, ' '), t[1], t.k, t[2], t[3]";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "many 3 4", 1L, 3L, 4L, null });
	}

	@Test
	public void test_a_keyed_field_after_50_positional_ones_overwrites_them() throws Exception {
		Object[] actual = run("local t = {" + as(50) + "[1] = 'k'}\nreturn t[1], t[50]");
		assertThat(actual).isEqualTo(new Object[] { "k", "a" });
	}

	@Test
	public void test_a_keyed_field_before_the_flush_is_overwritten() throws Exception {
		Object[] before = run("local t = {[1] = 'k', " + as(50) + "}\nreturn t[1]");
		assertThat(before).isEqualTo(new Object[] { "a" });
		Object[] within = run("local t = {" + as(49) + "[1] = 'k', 'b'}\nreturn t[1], t[50]");
		assertThat(within).isEqualTo(new Object[] { "a", "b" });
	}

	@Test
	public void test_the_positional_fields_are_flushed_when_the_51st_field_starts() throws Exception {
		Object[] actual = run("local t = {" + as(51) + "[50] = 'k', [51] = 'k'}\nreturn t[50], t[51]");
		assertThat(actual).isEqualTo(new Object[] { "k", "a" });
	}

	@Test
	public void test_every_group_of_50_is_flushed() throws Exception {
		Object[] actual = run("local t = {" + as(100) + "[100] = 'k', [50] = 'k', [51] = 'k', 'b'}\n"
				+ "return t[50], t[51], t[100], t[101]");
		assertThat(actual).isEqualTo(new Object[] { "k", "k", "k", "b" });
	}

	@Test
	public void test_varargs_at_the_end_after_a_flush() throws Exception {
		Object[] actual = run("local t = (function(...) return {" + as(50) + "[1] = 'k', ...} end)('x', 'y')\n"
				+ "return t[1], t[50], t[51], t[52]");
		assertThat(actual).isEqualTo(new Object[] { "k", "a", "x", "y" });
	}

	@Test
	public void test_a_positional_field_overwrites_a_keyed_one_before_it() throws Exception {
		Object[] actual = run("local t = {1, [1] = 2}\nreturn t[1]");
		assertThat(actual).isEqualTo(new Object[] { 1L });
	}

}
