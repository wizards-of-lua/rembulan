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
import org.junit.Test;

import java.io.ByteArrayOutputStream;

/**
 * A NaN whose sign bit is set is printed as {@code -nan}, as Lua 5.3 on Linux prints it, and
 * unary minus flips the sign also of a constant (issue #111). The NaNs are made from their
 * bits, so that the results don't depend on the processor; the expected values are PUC-Lua
 * 5.3.6's on Linux (glibc).
 */
public class LuaFormat_NaNSignTest extends TestBase {

	private static final String NANS = "local neg = string.unpack('>d', '\\xff\\xf8\\0\\0\\0\\0\\0\\0')\n"
			+ "local pos = string.unpack('>d', '\\x7f\\xf8\\0\\0\\0\\0\\0\\0')\n";

	@Test
	public void test_tostring() throws Exception {
		String program = NANS
				+ "return tostring(neg), tostring(pos), tostring(-neg), tostring(-pos),\n"
				+ "  neg .. '', pos .. '', tostring(math.abs(neg))";
		assertThat(run(program)).containsExactly("-nan", "nan", "nan", "-nan", "-nan", "nan", "nan");
	}

	@Test
	public void test_io_write() throws Exception {
		ByteArrayOutputStream output = captureOutput();
		run(NANS + "io.write(neg, ' ', pos)");
		assertThat(getString(output)).isEqualTo("-nan nan");
	}

	@Test
	public void test_format() throws Exception {
		String format = "'[%f] [%g] [%e] [%a] [%.3f] [%6.1f] [%-6f] [%06f] [%+f] [% f]"
				+ " [%G] [%E] [%A] [%q]'";
		String args = ", v, v, v, v, v, v, v, v, v, v, v, v, v, v";
		String program = NANS
				+ "local v = neg\n"
				+ "local a = string.format(" + format + args + ")\n"
				+ "v = pos\n"
				+ "return a, string.format(" + format + args + "), string.format('%5s|%-5s|', neg, pos)";
		assertThat(run(program)).containsExactly(
				"[-nan] [-nan] [-nan] [-nan] [-nan] [  -nan] [-nan  ] [  -nan] [-nan] [-nan]"
						+ " [-NAN] [-NAN] [-NAN] [-nan]",
				"[nan] [nan] [nan] [nan] [nan] [   nan] [nan   ] [   nan] [+nan] [ nan]"
						+ " [NAN] [NAN] [NAN] [nan]",
				" -nan|nan  |");
	}

	@Test
	public void test_constants_keep_their_sign() throws Exception {
		String program = "local z = 0\n"
				+ "local a, b = z/z, -(z/z)\n"
				+ "return string.pack('>d', a) ~= string.pack('>d', b), tostring(a) ~= tostring(b),\n"
				+ "  tostring(0/0) ~= tostring(-(0/0))";
		assertThat(run(program)).containsExactly(true, true, true);
	}

}
