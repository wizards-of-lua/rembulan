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
import net.sandius.rembulan.exec.DirectCallExecutor;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * {@code io.stdout} and {@code io.stderr} write to the host's streams, which may buffer, as
 * {@code System.out} does: their {@code flush} must reach those streams (#73), and
 * {@code setvbuf} decides when they write out (#75). {@code io.stderr} starts unbuffered, as C's
 * stderr. The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class IoLib_StdoutTest extends TestBase {

	private final ByteArrayOutputStream stdout = new ByteArrayOutputStream();
	private final ByteArrayOutputStream stderr = new ByteArrayOutputStream();
	private StateContext state;
	private Table env;

	private void install() {
		RuntimeEnvironment runtimeEnvironment = RuntimeEnvironments.system(System.in,
				new BufferedOutputStream(stdout), new BufferedOutputStream(stderr));
		state = StateContexts.newDefaultInstance();
		env = StandardLibrary.in(runtimeEnvironment).installInto(state);
		IoLib.installInto(state, env, runtimeEnvironment);
	}

	private Object[] exec(String program) throws Exception {
		LuaFunction main = CompilerChunkLoader.of("StdoutTest")
				.loadTextChunk(new Variable(env), "StdoutTest", program);
		return DirectCallExecutor.newExecutor().call(state, main);
	}

	private static String text(ByteArrayOutputStream stream) {
		return new String(stream.toByteArray(), StandardCharsets.UTF_8);
	}

	@Test
	public void test_file_flush__writes_out_what_standard_output_buffers() throws Exception {
		// Given:
		install();
		exec("io.stdout:write('hello')");
		assertThat(text(stdout)).isEmpty();

		// When:
		Object[] actual = exec("return io.stdout:flush()");

		// Then:
		assertThat(actual).isEqualTo(new Object[] { true });
		assertThat(text(stdout)).isEqualTo("hello");
	}

	@Test
	public void test_io_flush__flushes_the_default_output() throws Exception {
		// Given:
		install();

		// When:
		exec("io.write('a', 1, '\\n', 2.5) io.flush()");

		// Then:
		assertThat(text(stdout)).isEqualTo("a1\n2.5");
	}

	@Test
	public void test_file_flush__writes_out_what_standard_error_buffers() throws Exception {
		// Given:
		install();
		exec("io.stderr:setvbuf('full') io.stderr:write('error')");
		assertThat(text(stderr)).isEmpty();

		// When:
		exec("io.stderr:flush()");

		// Then:
		assertThat(text(stderr)).isEqualTo("error");
		assertThat(text(stdout)).isEmpty();
	}

	@Test
	public void test_standard_error__unbuffered_at_first() throws Exception {
		// Given:
		install();

		// When:
		exec("io.stderr:write('A', 1)");

		// Then:
		assertThat(text(stderr)).isEqualTo("A1");
	}

	@Test
	public void test_setvbuf_no__writes_out_each_write() throws Exception {
		// Given:
		install();

		// When:
		Object[] actual = exec("return io.stdout:setvbuf('no'), io.write('A\\n', 'B')");

		// Then:
		assertThat(actual[0]).isEqualTo(true);
		assertThat(text(stdout)).isEqualTo("A\nB");
	}

	@Test
	public void test_setvbuf_no__writes_out_what_is_buffered() throws Exception {
		// Given:
		install();
		exec("io.write('A')");
		assertThat(text(stdout)).isEmpty();

		// When:
		exec("io.stdout:setvbuf('no')");

		// Then:
		assertThat(text(stdout)).isEqualTo("A");
	}

	@Test
	public void test_setvbuf_line__writes_out_at_a_newline() throws Exception {
		// Given:
		install();
		exec("io.stdout:setvbuf('line') io.write('A')");
		assertThat(text(stdout)).isEmpty();

		// When:
		exec("io.write('B\\n')");

		// Then:
		assertThat(text(stdout)).isEqualTo("AB\n");
	}

	@Test
	public void test_setvbuf_full__the_stream_buffers_again() throws Exception {
		// Given:
		install();

		// When:
		exec("io.stdout:setvbuf('no') io.stdout:setvbuf('full') io.write('A\\n')");

		// Then:
		assertThat(text(stdout)).isEmpty();
	}

	@Test
	public void test_seek__a_negative_position_fails_with_invalid_argument() throws Exception {
		// Given:
		install();
		exec("io.write('abc')");

		// When:
		Object[] actual = exec("local a, b, c = io.stdout:seek('set', -1)\n"
				+ "local d, e, f = io.stdout:seek('cur', -4)\n"
				+ "return table.concat({ tostring(a), b, c, tostring(d), e, f, io.stdout:seek() }, ',')");

		// Then: the position stays where it was
		assertThat(actual[0].toString()).isEqualTo("nil,Invalid argument,22,nil,Invalid argument,22,3");
	}

	@Test
	public void test_close__a_standard_file_stays_open() throws Exception {
		// Given:
		install();

		// When:
		Object[] actual = exec("local function results(...) return select('#', ...) .. ':' .. tostring((...))\n"
				+ "    .. ':' .. tostring((select(2, ...))) end\n"
				+ "local result = { results(io.stdout:close()), results(io.stderr:close()),\n"
				+ "    results(io.stdin:close()), results(io.close()) }\n"
				+ "io.write('still open') io.flush()\n"
				+ "return table.concat(result, ',')");

		// Then: as Lua 5.3: nil and the message, without an error number
		String refused = "2:nil:cannot close standard file";
		assertThat(actual[0].toString()).isEqualTo(refused + "," + refused + "," + refused + "," + refused);
		assertThat(text(stdout)).isEqualTo("still open");
	}

}
