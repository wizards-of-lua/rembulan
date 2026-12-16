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
 * A multiple assignment stores from the last target to the first, at the line of the last
 * value, as PUC-Lua 5.3 does (issue #107). The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class IRTranslatorTransformer_StoreOrderTest extends TestBase {

	@Test
	public void test_a_target_assigned_twice_keeps_the_first_value() throws Exception {
		String program = "local a; a, a = 1, 2\n"
				+ "local t = {}; t.x, t.x = 1, 2\n"
				+ "return a, t.x";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 1L, 1L });
	}

	@Test
	public void test_newindex_from_the_last_target_to_the_first() throws Exception {
		String program = "local log = {}\n"
				+ "local u = setmetatable({}, {__newindex = function(_, k) log[#log + 1] = k end})\n"
				+ "u.x, u.y, u.z = 1, 2, 3\n"
				+ "return table.concat(log, ' ')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "z y x" });
	}

	@Test
	public void test_a_failing_store_leaves_the_targets_before_it() throws Exception {
		String program = "local b, c, n = 0, 0, nil\n"
				+ "local ok1 = pcall(function() b, n.x = 1, 2 end)\n"
				+ "local ok2 = pcall(function() n.x, c = 1, 2 end)\n"
				+ "return ok1, b, ok2, c";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { false, 0L, false, 2L });
	}

	@Test
	public void test_a_failing_store_is_at_the_line_of_the_last_value() throws Exception {
		String program = "local n\n"
				+ "local ok, msg = pcall(function()\n"
				+ "  n.x,\n"
				+ "  n.y\n"
				+ "  = 1,\n"
				+ "  2\n"
				+ "end)\n"
				+ "local ok2, msg2 = pcall(function()\n"
				+ "  n.x =\n"
				+ "  5\n"
				+ "end)\n"
				+ "return msg:match(':(%d+):'), msg2:match(':(%d+):')";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "6", "10" });
	}

}
