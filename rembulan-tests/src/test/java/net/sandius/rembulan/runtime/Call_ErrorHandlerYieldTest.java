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
 * A message handler of {@code xpcall} that yields while it handles an error raised after a
 * resume takes the error: the error isn't passed on as well (issue #108). PUC-Lua 5.3 doesn't
 * let a message handler yield; Rembulan does.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class Call_ErrorHandlerYieldTest extends TestBase {

	private static final String COROUTINE = "local co = coroutine.create(function()\n"
			+ "  local ok, msg = xpcall(function()\n"
			+ "    coroutine.yield(1)\n"
			+ "    error('x', 0)\n"
			+ "  end, function(m)\n"
			+ "    coroutine.yield(2)\n"
			+ "    return 'handled ' .. m\n"
			+ "  end)\n"
			+ "  coroutine.yield(tostring(ok) .. ' ' .. msg)\n"
			+ "  return 3\n"
			+ "end)\n";

	@Test
	public void test_handler_yields() throws Exception {
		String program = COROUTINE
				+ "local _, a = coroutine.resume(co)\n"
				+ "local ok, b = coroutine.resume(co)\n"
				+ "return a, ok, b";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { 1L, true, 2L });
	}

	@Test
	public void test_handler_goes_on_after_its_yield() throws Exception {
		String program = COROUTINE
				+ "coroutine.resume(co)\n"
				+ "coroutine.resume(co)\n"
				+ "local _, c = coroutine.resume(co)\n"
				+ "local _, d = coroutine.resume(co)\n"
				+ "return c, d, coroutine.status(co)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "false handled x", 3L, "dead" });
	}

}
