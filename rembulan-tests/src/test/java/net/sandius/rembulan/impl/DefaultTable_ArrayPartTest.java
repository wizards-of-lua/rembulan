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

package net.sandius.rembulan.impl;

import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * Tables have the array part and the node part of PUC-Lua 5.3, sized as there, so that the
 * border {@code #t} of a table with holes and the order of {@code pairs} are Lua's (issue #156).
 * The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class DefaultTable_ArrayPartTest extends TestBase {

	private static final String KEYS = "local function keys(t)\n"
			+ "  local r = {}\n"
			+ "  for k in pairs(t) do r[#r + 1] = tostring(k) end\n"
			+ "  return table.concat(r, ' ')\n"
			+ "end\n"
			+ "local function f(...) return ... end\n";

	@Test
	public void test_constructor_with_holes() throws Exception {
		Object[] actual = run("return #{1, nil, 3}, #{nil, nil, 3}, #{nil, 2}, #{1, nil}, #{nil},"
				+ " #{1, 2, nil, 4, nil}, #{1, 2, nil, 4}");
		assertThat(actual).isEqualTo(new Object[] { 3L, 3L, 2L, 1L, 0L, 2L, 4L });
	}

	@Test
	public void test_constructor_with_a_call_at_the_end() throws Exception {
		Object[] actual = run(KEYS
				+ "return #{f(1, nil, 3)}, #{1, nil, f(nil, 5)}, #{nil, nil, f()}, #{f(nil, nil)}, #{1, f(nil)}");
		assertThat(actual).isEqualTo(new Object[] { 3L, 4L, 0L, 0L, 1L });
	}

	@Test
	public void test_constructor_with_varargs() throws Exception {
		Object[] actual = run("local function g(...) return {...} end\n"
				+ "local function h(...) return {1, ...} end\n"
				+ "return #g(1, nil, 3), #g(nil, nil), #h(nil, nil, 4)");
		assertThat(actual).isEqualTo(new Object[] { 3L, 0L, 4L });
	}

	@Test
	public void test_constructor_with_more_than_50_values() throws Exception {
		// 1, 2, ..., 6, nil, 8, ..., 60 with every seventh value nil
		StringBuilder fields = new StringBuilder();
		for (int i = 1; i <= 60; i++) {
			fields.append(i % 7 == 0 ? "nil" : Integer.toString(i)).append(", ");
		}
		Object[] actual = run("return #{" + fields + "}, #{" + fields + "nil}");
		assertThat(actual).isEqualTo(new Object[] { 60L, 55L });
	}

	@Test
	public void test_constructor_with_keyed_fields() throws Exception {
		Object[] actual = run("return #{1, 2, [4] = 4}, #{1, 2, [3] = 3}, #{[1] = 1, [2] = 2, [3] = 3},"
				+ " #{[2] = 2, [3] = 3}, #{n = 1, nil, 2}");
		assertThat(actual).isEqualTo(new Object[] { 2L, 3L, 3L, 0L, 2L });
	}

	@Test
	public void test_pack_and_unpack() throws Exception {
		Object[] actual = run("return #table.pack(1, nil, 3), #table.pack(nil, nil), #table.pack(nil, 2),"
				+ " select('#', table.unpack(table.pack(1, nil, 3))), select('#', table.unpack({1, nil, 3}))");
		assertThat(actual).isEqualTo(new Object[] { 3L, 0L, 2L, 3L, 3L });
	}

	@Test
	public void test_appends() throws Exception {
		Object[] actual = run(KEYS
				+ "local t, b = {}, {}\n"
				+ "for i = 1, 10 do t[#t + 1] = i; b[#b + 1] = #t end\n"
				+ "t[5] = nil\n"
				+ "b[#b + 1] = #t\n"
				+ "t[#t + 1] = 11\n"
				+ "b[#b + 1] = #t\n"
				+ "return table.concat(b, ' '), keys(t)");
		assertThat(actual).isEqualTo(new Object[] { "1 2 3 4 5 6 7 8 9 10 10 11", "1 2 3 4 6 7 8 9 10 11" });
	}

	@Test
	public void test_fill_backwards() throws Exception {
		Object[] actual = run(KEYS
				+ "local t = {}\n"
				+ "for i = 10, 1, -1 do t[i] = i end\n"
				+ "return #t, keys(t)");
		assertThat(actual).isEqualTo(new Object[] { 10L, "1 2 3 4 5 6 7 8 9 10" });
	}

	@Test
	public void test_removals_from_the_end() throws Exception {
		Object[] actual = run(KEYS
				+ "local t, b = {}, {}\n"
				+ "for i = 1, 10 do t[i] = i end\n"
				+ "for i = 1, 10 do t[#t] = nil; b[#b + 1] = #t end\n"
				+ "return table.concat(b, ' '), keys(t)");
		assertThat(actual).isEqualTo(new Object[] { "9 8 7 6 5 4 3 2 1 0", "" });
	}

	@Test
	public void test_insert_and_remove() throws Exception {
		Object[] actual = run(KEYS
				+ "local t = {}\n"
				+ "for i = 1, 6 do table.insert(t, 1, i) end\n"
				+ "table.insert(t, 3, 'x')\n"
				+ "local b = {#t}\n"
				+ "for i = 1, 3 do table.remove(t, 1); b[#b + 1] = #t end\n"
				+ "return table.concat(b, ' '), keys(t)");
		assertThat(actual).isEqualTo(new Object[] { "7 6 5 4", "1 2 3 4" });
	}

	@Test
	public void test_pairs_order_of_mixed_keys() throws Exception {
		Object[] actual = run(KEYS
				+ "return keys({10, 20, 30, a = 1}),"
				+ " keys({[1.5] = 1, [true] = 2, [false] = 3, 1, 2, [-1] = 0, [0] = 0})");
		assertThat(actual).isEqualTo(new Object[] { "1 2 3 a", "1 2 false true 0 1.5 -1" });
	}

	@Test
	public void test_pairs_order_of_integer_keys_in_the_node_part() throws Exception {
		Object[] actual = run(KEYS
				+ "local t1, t2, t3 = {}, {}, {}\n"
				+ "for i = 1, 20 do t1[i * 2] = i end\n"
				+ "t2[1] = 1; t2[2] = 2; t2[4] = 4\n"
				+ "t3[3] = 3; t3[2] = 2; t3[1] = 1; t3[5] = 5\n"
				+ "return #t1, keys(t1), #t2, keys(t2), #t3, keys(t3)");
		assertThat(actual).isEqualTo(new Object[] {
				0L, "32 2 4 6 8 10 12 14 16 18 20 22 24 40 26 38 28 36 30 34",
				4L, "1 2 4",
				3L, "1 2 3 5" });
	}

	@Test
	public void test_float_keys() throws Exception {
		Object[] actual = run(KEYS
				+ "local t = {1, 2, 3}\n"
				+ "t[2.0] = 'two'; t[3.5] = 'f'\n"
				+ "return #t, t[2], keys(t)");
		assertThat(actual).isEqualTo(new Object[] { 3L, "two", "1 2 3 3.5" });
	}

	@Test
	public void test_nil_assigned_to_a_new_key_may_resize() throws Exception {
		// the new key takes a node, which makes the array part shrink
		Object[] actual = run("local t = {1, 2, 3, 4}\n"
				+ "t[1], t[2], t[3] = nil, nil, nil\n"
				+ "local before = #t\n"
				+ "t.x = nil\n"
				+ "return before, #t");
		assertThat(actual).isEqualTo(new Object[] { 4L, 0L });
	}

	@Test
	public void test_next_with_a_float_key_follows_its_own_hash() throws Exception {
		// as in Lua, a float with an integer value is not converted for next
		Object[] actual = run("local t = {}\n"
				+ "for i = 1, 4 do t[i * 10] = i end\n"
				+ "local r = {}\n"
				+ "for _, k in ipairs({10.0, 20.0, 30.0, 40.0}) do r[#r + 1] = tostring(pcall(next, t, k)) end\n"
				+ "return table.concat(r, ' '), pcall(next, {1}, 1.0), pcall(next, {[0] = 1, [-1] = 2}, -0.0)");
		assertThat(actual).isEqualTo(new Object[] { "false false true false", false, true, -1L, 2L });
	}

	@Test
	public void test_next_after_a_nil_in_the_array_part() throws Exception {
		Object[] actual = run("local ok, msg = pcall(next, {}, 1)\n"
				+ "return next({1, nil, 3}, 2), next({1, 2, 3}, 3), ok, msg");
		assertThat(actual).isEqualTo(new Object[] { 3L, null, false, "invalid key to 'next'" });
	}

}
