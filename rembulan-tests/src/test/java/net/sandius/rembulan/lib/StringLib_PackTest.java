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

import java.io.ByteArrayOutputStream;

/**
 * {@code string.pack}, {@code string.unpack} and {@code string.packsize} as in Lua 5.3
 * (issue #103): the official test suite's {@code tpack.lua}, and values and messages that it
 * checks only in part. The expected values are PUC-Lua 5.3.6's on Linux (x86-64).
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class StringLib_PackTest extends TestBase {

	private static final String HEX = "local function hex(s)\n"
			+ "  return (s:gsub('.', function(c) return string.format('%02x', c:byte()) end))\n"
			+ "end\n";

	/** Lua: the message of the error {@code f()} raises, without a position in front. */
	private static final String ERROR_OF = "local function errorOf(f)\n"
			+ "  local ok, msg = pcall(f)\n"
			+ "  assert(not ok, 'no error')\n"
			+ "  return (msg:gsub('^[^\\n]-:%d+: ', ''))\n"
			+ "end\n";

	@Test
	public void test_official_tpack_lua() throws Exception {
		ByteArrayOutputStream output = captureOutput();
		run(loadResource("/lua-5.3.4-tests/tpack.lua"));
		assertThat(getString(output)).startsWith("testing pack/unpack\n").endsWith("OK\n");
	}

	@Test
	public void test_pack() throws Exception {
		String program = HEX
				+ "return hex(string.pack('>i4 <i16 >I16', -2, -2, 2^53)),\n"
				+ "  hex(string.pack('f >d n', 1.1, -0.0, 1/0)),\n"
				+ "  hex(string.pack('c5 s1 z j', 'abc', 'abc', 'ab', math.mininteger)),\n"
				+ "  hex(string.pack('!4 b Xi4 b !b h i j', 1, 2, 1, 2, 3, 4)),\n"
				+ "  hex(string.pack('=I2>I2<I2 i4\\0i4', 1, 2, 3, 4, 5))";
		assertThat(run(program)).containsExactly(
				"fffffffe" + "feffffffffffffffffffffffffffffff" + "00000000000000000020000000000000",
				"cdcc8c3f" + "8000000000000000" + "7ff0000000000000",
				"6162630000" + "03616263" + "616200" + "0000000000000080",
				"0100000002" + "01" + "0200" + "03000000" + "00000000" + "0400000000000000",
				"010000020300" + "04000000");
	}

	@Test
	public void test_packsize() throws Exception {
		String program = "return string.packsize('i4 i8 !8 d'), string.packsize('!8 b d'),\n"
				+ "  string.packsize(''), string.packsize('c1073741824 c1073741823')";
		assertThat(run(program)).containsExactly(24L, 16L, 0L, 2147483647L);
	}

	@Test
	public void test_unpack() throws Exception {
		String program = HEX
				+ "local t = {\n"
				+ "  {string.unpack('>i4', '\\255\\255\\255\\254')},\n"
				+ "  {string.unpack('I4 i16', '\\255\\255\\255\\255' .. string.rep('\\255', 16))},\n"
				+ "  {string.unpack('i9', '\\0\\0\\0\\0\\0\\0\\0\\128\\255')},\n"
				+ "  {string.unpack('c3', 'abcdef', -3)},\n"
				+ "  {string.unpack('z z', 'ab\\0cd\\0')},\n"
				+ "  {string.unpack('z', 'abc')},\n"
				+ "  {string.unpack('!4 i4', 'xx\\2\\0\\0\\0\\0\\0', 2)},\n"
				+ "  {string.unpack('', 'abc', 4)},\n"
				+ "}\n"
				+ "for i, r in ipairs(t) do t[i] = table.concat(r, ' ') end\n"
				+ "return table.concat(t, '|'), string.unpack('f', string.pack('f', 1.1))";
		assertThat(run(program)).containsExactly(
				"-2 5|4294967295 -1 21|-9223372036854775808 10|def 7|ab cd 7|abc 5|0 9|4",
				(double) 1.1f, 5L);
	}

	@Test
	public void test_error_messages() throws Exception {
		String[] calls = {
				"pack('i2', 1e6)",
				"pack('B', -1)",
				"pack('c2', 'abc')",
				"pack('s1', string.rep('x', 256))",
				"pack('z', 'a\\0b')",
				"pack('c')",
				"pack('i17', 1)",
				"pack('\\200')",
				"pack('X<')",
				"pack('!4 i3', 1)",
				"packsize('s')",
				"packsize('c2147483647')",
				"packsize('c1073741824 c1073741824')",
				"unpack('i4', 'abc')",
				"unpack('s1', '\\4abc')",
				"unpack('zb', 'abc')",
				"unpack('c3', 'abcdef', 0)",
				"unpack('i9', '\\0\\0\\0\\0\\0\\0\\0\\0\\1')" };
		StringBuilder program = new StringBuilder(ERROR_OF).append("return table.concat({\n");
		for (String call : calls) {
			// not a tail call, so that the message names the function as Lua does
			program.append("  errorOf(function() local r = string.").append(call).append(" return r end),\n");
		}
		program.append("}, '\\n')");
		assertThat(run(program.toString())).containsExactly(String.join("\n",
				"bad argument #2 to 'pack' (integer overflow)",
				"bad argument #2 to 'pack' (unsigned overflow)",
				"bad argument #2 to 'pack' (string longer than given size)",
				"bad argument #2 to 'pack' (string length does not fit in given size)",
				"bad argument #2 to 'pack' (string contains zeros)",
				"missing size for format option 'c'",
				"integral size (17) out of limits [1,16]",
				"invalid format option '<\\200>'",
				"bad argument #1 to 'pack' (invalid next option for option 'X')",
				"bad argument #1 to 'pack' (format asks for alignment not power of 2)",
				"bad argument #1 to 'packsize' (variable-length format)",
				"invalid format option '7'",
				"bad argument #1 to 'packsize' (format result too large)",
				"bad argument #2 to 'unpack' (data string too short)",
				"bad argument #2 to 'unpack' (data string too short)",
				"bad argument #2 to 'unpack' (data string too short)",
				"bad argument #3 to 'unpack' (initial position out of string)",
				"9-byte integer does not fit into Lua Integer"));
	}

}
