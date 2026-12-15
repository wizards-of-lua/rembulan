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
 * {@code file:read("n")} reads numbers as Lua 5.3's {@code read_number} does (#66): hexadecimal
 * ones too, and it takes the longest prefix that can start a numeral, even if that is none. Each
 * test gives what {@code read("n")} returns and what is left in the file; the expected values are
 * PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class IoLib_ReadNumberTest extends TestBase {

  private static final String PROGRAM = "" //
      + "local f = io.open(...)\n" //
      + "local n = f:read('n')\n" //
      + "local rest = f:read('a')\n" //
      + "f:close()\n" //
      + "return n, rest\n";

  /** Reads a number from a file with {@code content}: the number and the rest of the file. */
  private Object[] readNumber(String content) throws Exception {
    Path path = createTempFile(content);
    return run(PROGRAM, path.toString());
  }

  @Test
  public void test_hexadecimal_integers() throws Exception {
    assertThat(readNumber("0x10")).containsExactly(16L, "");
    assertThat(readNumber("0X1F rest")).containsExactly(31L, " rest");
    assertThat(readNumber("0x1e2")).containsExactly(482L, "");
    assertThat(readNumber("0xffffffffffffffff")).containsExactly(-1L, "");
  }

  @Test
  public void test_hexadecimal_floats() throws Exception {
    assertThat(readNumber("0x1p4")).containsExactly(16.0, "");
    assertThat(readNumber("0x1P-2")).containsExactly(0.25, "");
    assertThat(readNumber("0x1.8p1")).containsExactly(3.0, "");
    assertThat(readNumber("0x.8")).containsExactly(0.5, "");
    assertThat(readNumber("0x1p4x")).containsExactly(16.0, "x");
  }

  @Test
  public void test_signed_and_empty_hexadecimal_numerals() throws Exception {
    // the conversion of what was read (#69)
    assertThat(readNumber("-0x10")).containsExactly(-16L, "");
    assertThat(readNumber("0x")).containsExactly(null, "");
    assertThat(readNumber("0xg")).containsExactly(null, "g");
  }

  @Test
  public void test_several_numbers() throws Exception {
    Path path = createTempFile("12 0x10 abc");
    assertThat(run("local f = io.open(...) return f:read('n', 'n', 'n')", path.toString()))
        .containsExactly(12L, 16L, null);
  }

  @Test
  public void test_decimal_numbers() throws Exception {
    assertThat(readNumber("  \t\n 42")).containsExactly(42L, "");
    assertThat(readNumber("\u000b7")).containsExactly(7L, "");
    assertThat(readNumber("00012")).containsExactly(12L, "");
    assertThat(readNumber("0")).containsExactly(0L, "");
    assertThat(readNumber(".5")).containsExactly(0.5, "");
    assertThat(readNumber("5.")).containsExactly(5.0, "");
    assertThat(readNumber("-.5")).containsExactly(-0.5, "");
    assertThat(readNumber("1E2")).containsExactly(100.0, "");
    assertThat(readNumber("1e+5x")).containsExactly(100000.0, "x");
    assertThat(readNumber("9223372036854775807")).containsExactly(Long.MAX_VALUE, "");
    assertThat(readNumber("9223372036854775808")).containsExactly(9.223372036854776E18, "");
    assertThat(readNumber("1 2")).containsExactly(1L, " 2");
    assertThat(readNumber("123abc")).containsExactly(123L, "abc");
  }

  @Test
  public void test_what_is_no_numeral_is_read_all_the_same() throws Exception {
    // as Lua 5.3: the bytes that could start a numeral are gone, the first other one is not
    assertThat(readNumber("1.2.3")).containsExactly(1.2, ".3");
    assertThat(readNumber("1e5e5")).containsExactly(100000.0, "e5");
    assertThat(readNumber("1e")).containsExactly(null, "");
    assertThat(readNumber("1e+")).containsExactly(null, "");
    assertThat(readNumber("0x1p")).containsExactly(null, "");
    assertThat(readNumber("0x.p1")).containsExactly(null, "p1");
    assertThat(readNumber(".")).containsExactly(null, "");
    assertThat(readNumber("-")).containsExactly(null, "");
    assertThat(readNumber("--1")).containsExactly(null, "-1");
    assertThat(readNumber("+-1")).containsExactly(null, "-1");
    assertThat(readNumber("0e")).containsExactly(null, "");
    assertThat(readNumber("1,5")).containsExactly(1L, ",5");
  }

  @Test
  public void test_nothing_that_starts_a_numeral() throws Exception {
    assertThat(readNumber("abc")).containsExactly(null, "abc");
    assertThat(readNumber("e5")).containsExactly(null, "e5");
    assertThat(readNumber("")).containsExactly(null, "");
    assertThat(readNumber("   ")).containsExactly(null, "");
  }

  @Test
  public void test_at_most_200_bytes() throws Exception {
    // as Lua's L_MAXLENNUM: a longer numeral fails after 200 bytes
    assertThat(readNumber(repeat('1', 200))).containsExactly(1.1111111111111111E199, "");
    assertThat(readNumber(repeat('1', 201))).containsExactly(null, "1");
  }

  private static String repeat(char c, int n) {
    StringBuilder b = new StringBuilder();
    for (int i = 0; i < n; i++) {
      b.append(c);
    }
    return b.toString();
  }

}
