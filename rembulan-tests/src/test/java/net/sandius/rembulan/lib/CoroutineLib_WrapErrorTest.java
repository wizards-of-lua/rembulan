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

import java.util.ArrayList;
import java.util.List;

/**
 * A function that {@code coroutine.wrap} made puts the position of its caller in front of a
 * string error of its coroutine, as in Lua 5.3 (issue #106); other error values pass unchanged.
 * The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class CoroutineLib_WrapErrorTest extends TestBase {

	private static final String C = "LuaProgramChunk";

	private List<String> results(String program) throws Exception {
		List<String> result = new ArrayList<>();
		for (Object value : run(program)) {
			result.add(String.valueOf(value));
		}
		return result;
	}

	@Test
	public void test_a_string_error_gets_the_position_of_the_caller() throws Exception {
		String program = "local co = coroutine.wrap(function() error('x', 0) end)\n"
				+ "local _, a = pcall(function()\n"
				+ "  co()\n"
				+ "end)\n"
				+ "co = coroutine.wrap(function() error('x') end)\n"
				+ "local _, b = pcall(function() co() end)\n"
				+ "co = coroutine.wrap(function() local x = nil + 1 end)\n"
				+ "local _, c = pcall(function() co() end)\n"
				+ "return a, b, c";
		assertThat(results(program)).containsExactly(
				C + ":3: x",
				C + ":6: " + C + ":5: x",
				C + ":8: " + C + ":7: attempt to perform arithmetic on a nil value");
	}

	@Test
	public void test_after_a_yield() throws Exception {
		String program = "local co = coroutine.wrap(function() coroutine.yield(1) error('y', 0) end)\n"
				+ "local one = co()\n"
				+ "local _, a = pcall(function() co() end)\n"
				+ "local _, b = pcall(function() co() end)\n"
				+ "return one, a, b";
		assertThat(results(program)).containsExactly("1", C + ":3: y", C + ":4: cannot resume dead coroutine");
	}

	@Test
	public void test_nested_wraps() throws Exception {
		String program = "local inner = coroutine.wrap(function() error('x', 0) end)\n"
				+ "local outer = coroutine.wrap(function()\n"
				+ "  inner()\n"
				+ "end)\n"
				+ "local _, a = pcall(function() outer() end)\n"
				+ "return a";
		assertThat(results(program)).containsExactly(C + ":5: " + C + ":3: x");
	}

	@Test
	public void test_other_values_pass_unchanged() throws Exception {
		String program = "local t = {}\n"
				+ "local co = coroutine.wrap(function() error(t) end)\n"
				+ "local _, a = pcall(function() co() end)\n"
				+ "co = coroutine.wrap(function() error(42, 0) end)\n"
				+ "local _, b = pcall(function() co() end)\n"
				+ "co = coroutine.wrap(function() error(nil) end)\n"
				+ "local _, c = pcall(function() co() end)\n"
				+ "return a == t, math.type(b), b, c";
		assertThat(results(program)).containsExactly("true", "integer", "42", "null");
	}

	@Test
	public void test_called_by_a_java_function_no_position() throws Exception {
		String program = "local co = coroutine.wrap(function() error('x', 0) end)\n"
				+ "local _, a = pcall(co)\n"
				+ "return a";
		assertThat(results(program)).containsExactly("x");
	}

}
