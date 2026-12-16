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

package net.sandius.rembulan.runtime;

import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * Coroutines nested without end raise "C stack overflow" at 200 levels, as in Lua 5.3
 * (issue #96), instead of using up the Java heap. PUC-Lua 5.3.6 stops a few levels earlier,
 * since its host program uses some of the levels.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class Call_CoroutineNestingTest extends TestBase {

	@Test
	public void test_wrap_nested_without_end() throws Exception {
		String program = "local depth = 0\n"
				+ "local function f() depth = depth + 1; return coroutine.wrap(f)() end\n"
				+ "local ok, msg = pcall(f)\n"
				+ "return ok, msg, depth";
		Object[] actual = run(program);
		// each wrap function adds the position of its caller, as in Lua 5.3
		StringBuilder expected = new StringBuilder();
		for (int i = 0; i < 200; i++) {
			expected.append("LuaProgramChunk:2: ");
		}
		expected.append("C stack overflow");
		assertThat(actual).isEqualTo(new Object[] { false, expected.toString(), 200L });
	}

	@Test
	public void test_resume_nested_without_end() throws Exception {
		String program = "local depth, innermost = 0\n"
				+ "local function g()\n"
				+ "  depth = depth + 1\n"
				+ "  local co = coroutine.create(g)\n"
				+ "  local ok, msg = coroutine.resume(co)\n"
				+ "  if not ok then innermost = {msg, coroutine.status(co)} end\n"
				+ "end\n"
				+ "g()\n"
				+ "return innermost[1], innermost[2], depth";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "C stack overflow", "suspended", 200L });
	}

	@Test
	public void test_coroutines_work_after_the_limit() throws Exception {
		String program = "local function f() return coroutine.wrap(f)() end\n"
				+ "pcall(f)\n"
				+ "local function nest(n) if n == 0 then return 'end' end\n"
				+ "  return coroutine.wrap(nest)(n - 1) end\n"
				+ "return nest(150), coroutine.isyieldable()";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "end", false });
	}

}
