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

import java.nio.file.Path;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;
import net.sandius.rembulan.testenv.TestBase;

/**
 * A float becomes a string as in Lua 5.3 (#70): {@code %.14g}, and {@code ".0"} if that looks like
 * an integer; {@code io.write} without the {@code ".0"}. The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class BasicLib_ToStringFloatTest extends TestBase {

  private Object tostring(String expression) throws Exception {
    return run("return tostring(" + expression + ")")[0];
  }

  @Test
  public void test_fourteen_significant_digits() throws Exception {
    assertThat(tostring("0.1")).isEqualTo("0.1");
    assertThat(tostring("0.1 + 0.2")).isEqualTo("0.3");
    assertThat(tostring("1/3")).isEqualTo("0.33333333333333");
    assertThat(tostring("3.14159265358979")).isEqualTo("3.1415926535898");
    assertThat(tostring("0.5")).isEqualTo("0.5");
  }

  @Test
  public void test_exponents() throws Exception {
    assertThat(tostring("2^63")).isEqualTo("9.2233720368548e+18");
    assertThat(tostring("2^53")).isEqualTo("9.007199254741e+15");
    assertThat(tostring("1e15")).isEqualTo("1e+15");
    assertThat(tostring("1e14")).isEqualTo("1e+14");
    assertThat(tostring("123456789012345.0")).isEqualTo("1.2345678901234e+14");
    assertThat(tostring("1e100")).isEqualTo("1e+100");
    assertThat(tostring("1e-5")).isEqualTo("1e-05");
    assertThat(tostring("123e-7")).isEqualTo("1.23e-05");
    assertThat(tostring("1.7976931348623157e308")).isEqualTo("1.7976931348623e+308");
    assertThat(tostring("5e-324")).isEqualTo("4.9406564584125e-324");
  }

  @Test
  public void test_rounding_of_the_exact_value() throws Exception {
    assertThat(tostring("99999999999999.5")).isEqualTo("1e+14");
    assertThat(tostring("9.99999999999995")).isEqualTo("10.0");
  }

  @Test
  public void test_like_an_integer__dot_zero() throws Exception {
    assertThat(tostring("1.0")).isEqualTo("1.0");
    assertThat(tostring("-0.0")).isEqualTo("-0.0");
    assertThat(tostring("100.0")).isEqualTo("100.0");
    assertThat(tostring("1/0")).isEqualTo("inf");
    assertThat(tostring("-1/0")).isEqualTo("-inf");
  }

  @Test
  public void test_concatenation_format_and_table_concat() throws Exception {
    assertThat(run("return 1.0 .. '|' .. 2^63, string.format('%s %s', 1.0, 0.1 + 0.2), "
        + "table.concat({1.0, 2.5, 3}, ',')"))
        .containsExactly("1.0|9.2233720368548e+18", "1.0 0.3", "1.0,2.5,3");
  }

  @Test
  public void test_io_write__without_dot_zero() throws Exception {
    Path path = createTempFile("");
    Object[] actual = run("local f = io.open(..., 'w')\n"
        + "f:write(1.0, ' ', -0.0, ' ', 100.0, ' ', 0.1, ' ', 2^63, ' ', 1/0, ' ', 7)\n"
        + "f:close()\n"
        + "f = io.open(...)\n"
        + "local s = f:read('a')\n"
        + "f:close()\n"
        + "return s", path.toString());
    assertThat(actual).containsExactly("1 -0 100 0.1 9.2233720368548e+18 inf 7");
  }

}
