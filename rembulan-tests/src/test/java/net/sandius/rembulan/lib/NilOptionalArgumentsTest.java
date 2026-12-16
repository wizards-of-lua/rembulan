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

import java.nio.file.Path;

/**
 * A nil in an optional argument means the argument is absent, as in Lua 5.3 (issue #130).
 * The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class NilOptionalArgumentsTest extends TestBase {

	@Test
	public void test_math_log_and_atan() throws Exception {
		String program = "return math.log(8, nil) == math.log(8), math.atan(1, nil) == math.atan(1),\n"
				+ "  math.atan(1, nil) == math.atan(1, 1)";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { true, true, true });
	}

	@Test
	public void test_io_open_and_seek() throws Exception {
		Path path = createTempFile("hello");
		String program = "local f = io.open(..., nil)\n"
				+ "local content = f:read('a')\n"
				+ "f:seek('set', 1)\n"
				+ "local a = f:seek(nil)\n"
				+ "local b = f:seek(nil, 2)\n"
				+ "local c = f:seek('set', nil)\n"
				+ "f:close()\n"
				+ "return content, a, b, c";
		Object[] actual = run(program, path.toString());
		assertThat(actual).isEqualTo(new Object[] { "hello", 1L, 3L, 0L });
	}

	@Test
	public void test_io_input_and_output() throws Exception {
		String program = "local i, o = io.input(), io.output()\n"
				+ "return io.input(nil) == i, io.output(nil) == o, io.input() == i, io.output() == o";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { true, true, true, true });
	}

}
