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

package net.sandius.rembulan;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * The conversion of strings to numbers, for {@code tonumber} and arithmetic on strings, accepts
 * what Lua 5.3 accepts and nothing else (#69). The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class ConversionsTest {

  private static Number numberOf(String s) {
    return Conversions.numericalValueOf(ByteString.of(s));
  }

  @Test
  public void test_signed_hexadecimal_integers_are_integers() {
    assertThat(numberOf("-0x10")).isEqualTo(-16L);
    assertThat(numberOf("+0x10")).isEqualTo(16L);
    assertThat(numberOf("0X1f")).isEqualTo(31L);
    assertThat(numberOf("0xffffffffffffffff")).isEqualTo(-1L);
    assertThat(numberOf("-0xffffffffffffffff")).isEqualTo(1L);
    assertThat(numberOf("0x10000000000000000")).isEqualTo(0L);
  }

  @Test
  public void test_a_hexadecimal_numeral_needs_a_digit() {
    assertThat(numberOf("0x")).isNull();
    assertThat(numberOf("-0x")).isNull();
    assertThat(numberOf("0x.")).isNull();
    assertThat(numberOf("0xg")).isNull();
    assertThat(numberOf("0x 10")).isNull();
  }

  @Test
  public void test_no_java_syntax() {
    assertThat(numberOf("1f")).isNull();
    assertThat(numberOf("1d")).isNull();
    assertThat(numberOf("1F")).isNull();
    assertThat(numberOf("1D")).isNull();
    assertThat(numberOf("Infinity")).isNull();
    assertThat(numberOf("-Infinity")).isNull();
    assertThat(numberOf("NaN")).isNull();
    assertThat(numberOf("inf")).isNull();
    assertThat(numberOf("nan")).isNull();
    assertThat(numberOf("1_000")).isNull();
    assertThat(numberOf("0b101")).isNull();
  }

  @Test
  public void test_floats() {
    assertThat(numberOf("0x1p4")).isEqualTo(16.0);
    assertThat(numberOf("0x1P-2")).isEqualTo(0.25);
    assertThat(numberOf("0x.8")).isEqualTo(0.5);
    assertThat(numberOf("0x1.")).isEqualTo(1.0);
    assertThat(numberOf("-0x1.8p1")).isEqualTo(-3.0);
    assertThat(numberOf("1e5")).isEqualTo(100000.0);
    assertThat(numberOf("1E-2")).isEqualTo(0.01);
    assertThat(numberOf("1.")).isEqualTo(1.0);
    assertThat(numberOf(".5")).isEqualTo(0.5);
    assertThat(numberOf("0012.5")).isEqualTo(12.5);
    assertThat(numberOf("1e400")).isEqualTo(Double.POSITIVE_INFINITY);
    assertThat(numberOf("-1e400")).isEqualTo(Double.NEGATIVE_INFINITY);
    assertThat(numberOf("1e-400")).isEqualTo(0.0);
  }

  @Test
  public void test_incomplete_numerals() {
    assertThat(numberOf("1e")).isNull();
    assertThat(numberOf("1e+")).isNull();
    assertThat(numberOf("0x1p")).isNull();
    assertThat(numberOf("0x1p+")).isNull();
    assertThat(numberOf(".")).isNull();
    assertThat(numberOf("-")).isNull();
    assertThat(numberOf("+")).isNull();
    assertThat(numberOf("")).isNull();
    assertThat(numberOf("--1")).isNull();
    assertThat(numberOf("+-1")).isNull();
    assertThat(numberOf("- 1")).isNull();
    assertThat(numberOf("1 0")).isNull();
    assertThat(numberOf("1..2")).isNull();
    assertThat(numberOf("1e5.5")).isNull();
    assertThat(numberOf("12e3e4")).isNull();
  }

  @Test
  public void test_decimal_integers_and_their_limits() {
    assertThat(numberOf("+10")).isEqualTo(10L);
    assertThat(numberOf("00012")).isEqualTo(12L);
    assertThat(numberOf("9223372036854775807")).isEqualTo(Long.MAX_VALUE);
    assertThat(numberOf("-9223372036854775808")).isEqualTo(Long.MIN_VALUE);
    // too big for an integer: a float
    assertThat(numberOf("9223372036854775808")).isEqualTo(9.223372036854775808E18);
    assertThat(numberOf("-9223372036854775809")).isEqualTo(-9.223372036854775809E18);
  }

  @Test
  public void test_only_c_white_space_around() {
    assertThat(numberOf(" 10 ")).isEqualTo(10L);
    assertThat(numberOf("\t10\n")).isEqualTo(10L);
    assertThat(numberOf("\u000b10\f")).isEqualTo(10L);
    assertThat(numberOf("\r10")).isEqualTo(10L);
    assertThat(numberOf("  0x10  ")).isEqualTo(16L);
    // Java's trim would take these too
    assertThat(numberOf("10\0")).isNull();
    assertThat(numberOf("\u000010")).isNull();
    assertThat(numberOf("\u00015")).isNull();
  }

}
