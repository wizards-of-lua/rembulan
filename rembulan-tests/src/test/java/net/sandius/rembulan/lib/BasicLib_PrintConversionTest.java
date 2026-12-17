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
 * {@code print} writes what the global {@code tostring} returns for each argument, a number
 * converted to a string, and writes the tab in front of an argument after that argument is
 * converted, so that an error in the conversion leaves no tab (issue #152). The expected values
 * are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class BasicLib_PrintConversionTest extends TestBase {

	@Test
	public void test_a_number_from_tostring_is_written() throws Exception {
		ByteArrayOutputStream output = captureOutput();
		run("tostring = function(v) if v == 'b' then return 1.5 end return 42 end\n"
				+ "print('a', 'b')");
		assertThat(getString(output)).isEqualTo("42\t1.5\n");
	}

	@Test
	public void test_other_values_from_tostring_are_an_error() throws Exception {
		ByteArrayOutputStream output = captureOutput();
		Object[] actual = run("local t = {}\n"
				+ "for i, v in ipairs({true, {}, print}) do\n"
				+ "  tostring = function() return v end\n"
				+ "  t[i] = select(2, pcall(print, 'a'))\n"
				+ "end\n"
				+ "tostring = function() end\n"
				+ "t[4] = select(2, pcall(print, 'a'))\n"
				+ "return table.unpack(t, 1, 4)");
		String m = "'tostring' must return a string to 'print'";
		assertThat(actual).containsExactly(m, m, m, m);
		assertThat(getString(output)).isEmpty();
	}

	@Test
	public void test_the_tab_follows_the_conversion() throws Exception {
		ByteArrayOutputStream output = captureOutput();
		run("local w = setmetatable({}, {__tostring = function() io.write('<w>') return 'T' end})\n"
				+ "local e = setmetatable({}, {__tostring = function() error('E') end})\n"
				+ "print('a', w)\n"
				+ "pcall(print, 'b', e, 'c')\n"
				+ "print('|')");
		assertThat(getString(output)).isEqualTo("a<w>\tT\nb|\n");
	}

}
