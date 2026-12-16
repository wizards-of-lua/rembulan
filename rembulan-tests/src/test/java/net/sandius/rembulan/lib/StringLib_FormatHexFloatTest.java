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
 * {@code string.format} writes {@code %a} and {@code %A} as C does, and {@code %s} with a width
 * or precision raises an error for a string that contains zeros, as in Lua 5.3 (issue #101). The
 * expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class StringLib_FormatHexFloatTest extends TestBase {

	private static final String FORMAT = "local nums = {\n"
			+ "  1, 0.5, 0.0, -0.0, 0.1, 5e-324, 3.5, 255.5, -2.0, 1/3, -7.0\n"
			+ "}\n"
			+ "local function format(f)\n"
			+ "  local t = {}\n"
			+ "  for _, n in ipairs(nums) do t[#t + 1] = string.format(f, n) end\n"
			+ "  return table.concat(t, ' ')\n"
			+ "end\n";

	private String run1(String program) throws Exception {
		return String.valueOf(run(FORMAT + program)[0]);
	}

	@Test
	public void test_a() throws Exception {
		assertThat(run1("return format('%a')")).isEqualTo("0x1p+0 0x1p-1 0x0p+0 -0x0p+0 0x1.999999999999ap-4 "
				+ "0x0.0000000000001p-1022 0x1.cp+1 0x1.ffp+7 -0x1p+1 0x1.5555555555555p-2 -0x1.cp+2");
		assertThat(run1("return format('%A')")).isEqualTo("0X1P+0 0X1P-1 0X0P+0 -0X0P+0 0X1.999999999999AP-4 "
				+ "0X0.0000000000001P-1022 0X1.CP+1 0X1.FFP+7 -0X1P+1 0X1.5555555555555P-2 -0X1.CP+2");
	}

	@Test
	public void test_a_with_a_precision() throws Exception {
		assertThat(run1("return format('%.3a')")).isEqualTo("0x1.000p+0 0x1.000p-1 0x0.000p+0 -0x0.000p+0 "
				+ "0x1.99ap-4 0x0.000p-1022 0x1.c00p+1 0x1.ff0p+7 -0x1.000p+1 0x1.555p-2 -0x1.c00p+2");
		assertThat(run1("return format('%.0a')")).isEqualTo("0x1p+0 0x1p-1 0x0p+0 -0x0p+0 0x2p-4 0x0p-1022 "
				+ "0x2p+1 0x2p+7 -0x1p+1 0x1p-2 -0x2p+2");
		// half way: to the even digit
		assertThat(run1("return string.format('%.0a %.0a %.1a %.1a %.1a %.15a',\n"
				+ "  1.5, 2.5, 0x1.08p0, 0x1.18p0, 0x1.fffffffffffffp0, 0.5)"))
				.isEqualTo("0x2p+0 0x1p+1 0x1.0p+0 0x1.2p+0 0x2.0p+0 0x1.000000000000000p-1");
	}

	@Test
	public void test_a_with_flags() throws Exception {
		assertThat(run1("return string.format('%#a|%#.0a|%12a|%-12a|%+a|% a|%012a|%012a',\n"
				+ "  1.0, 0.1, 0.5, 0.5, 1.0, 1.0, -2.0, 3.5)"))
				.isEqualTo("0x1.p+0|0x2.p-4|      0x1p-1|0x1p-1      |+0x1p+0| 0x1p+0|"
						+ "-0x000001p+1|0x00001.cp+1");
	}

	@Test
	public void test_infinity_in_upper_case() throws Exception {
		assertThat(run1("return string.format('%a %A %E %G %e %010A|%-6G|',\n"
				+ "  1/0, -1/0, 1/0, -1/0, 1/0, 1/0, 1/0)"))
				.isEqualTo("inf -INF INF -INF inf        INF|INF   |");
	}

	@Test
	public void test_s_with_zeros() throws Exception {
		String program = "local t = {}\n"
				+ "for _, f in ipairs{'%10s', '%-3s', '%.1s', '%5.1s'} do\n"
				+ "  local ok, e = pcall(function() local s = string.format(f, 'a\\0b') return s end)\n"
				+ "  t[#t + 1] = e\n"
				+ "end\n"
				+ "return table.concat(t, '\\n'),\n"
				+ "  #string.format('%s', 'a\\0b'), #string.format('%s|', 'a\\0b')";
		assertThat(run(FORMAT + program)).isEqualTo(new Object[] {
				"LuaProgramChunk:11: bad argument #2 to 'format' (string contains zeros)\n"
						+ "LuaProgramChunk:11: bad argument #2 to 'format' (string contains zeros)\n"
						+ "LuaProgramChunk:11: bad argument #2 to 'format' (string contains zeros)\n"
						+ "LuaProgramChunk:11: bad argument #2 to 'format' (string contains zeros)",
				3L, 4L });
	}

}
