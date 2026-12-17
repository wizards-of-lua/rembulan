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

import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.Variable;
import net.sandius.rembulan.compiler.CompilerChunkLoader;
import net.sandius.rembulan.env.RuntimeEnvironment;
import net.sandius.rembulan.env.RuntimeEnvironments;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * A runtime environment without standard streams: {@code io.stdin} and {@code io.stdout} are
 * undefined (see {@link StandardLibrary#in}), and what uses the default files raises an error,
 * as for a closed standard file.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class IoLib_NoStandardStreamsTest extends TestBase {

	private Object[] runWithoutStreams(String program) throws Exception {
		RuntimeEnvironment runtimeEnvironment = RuntimeEnvironments.system(null, null, null);
		StateContext state = StateContexts.newDefaultInstance();
		Table env = StandardLibrary.in(runtimeEnvironment).installInto(state);
		LuaFunction main = CompilerChunkLoader.of(compilerSettings(), "NoStandardStreams")
				.loadTextChunk(new Variable(env), "test", program);
		return call(state, main);
	}

	@Test
	public void test_no_standard_files() throws Exception {
		Object[] actual = runWithoutStreams("return io.stdin, io.stdout, io.input(), io.output()");

		assertThat(actual).isEqualTo(new Object[] { null, null, null, null });
	}

	@Test
	public void test_write_without_standard_output() throws Exception {
		Object[] actual = runWithoutStreams("return pcall(io.write, 'x')");

		assertThat(actual).isEqualTo(new Object[] { false, "standard output file is closed" });
	}

	@Test
	public void test_read_without_standard_input() throws Exception {
		Object[] actual = runWithoutStreams("return pcall(io.read)");

		assertThat(actual).isEqualTo(new Object[] { false, "standard input file is closed" });
	}

	@Test
	public void test_flush_without_standard_output() throws Exception {
		Object[] actual = runWithoutStreams("return pcall(io.flush)");

		assertThat(actual).isEqualTo(new Object[] { false, "standard output file is closed" });
	}

}
