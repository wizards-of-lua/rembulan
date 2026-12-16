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
 * assert raises its message as it is, like error, as in Lua 5.3 (issue #134).
 * The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class BasicLib_AssertMessageTest extends TestBase {

	@Test
	public void test_number_message() throws Exception {
		String program = "local ok1, e1 = pcall(assert, false, 5)\n"
				+ "local ok2, e2 = pcall(function() assert(false, 2.5) end)\n"
				+ "return ok1, math.type(e1), e1, ok2, math.type(e2), e2";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { false, "integer", 5L, false, "float", 2.5 });
	}

	@Test
	public void test_other_messages() throws Exception {
		String program = "local t = {}\n"
				+ "local ok1, e1 = pcall(function() assert(false, t) end)\n"
				+ "local ok2, e2 = pcall(function() assert(nil, nil) end)\n"
				+ "local ok3, e3 = pcall(assert, false, 'x')\n"
				+ "return e1 == t, e2, e3";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { true, null, "x" });
	}

}
