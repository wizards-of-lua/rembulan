/*
 * Copyright 2018 Michael Karneim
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

package net.sandius.rembulan.lib.io;

import java.nio.ByteBuffer;

import net.sandius.rembulan.ByteString;
import net.sandius.rembulan.Conversions;

/**
 * Reads a number for {@code file:read("n")} as Lua 5.3's {@code read_number} does: skips white
 * space, then takes the longest prefix that can start a numeral (an optional sign, {@code 0x} for
 * a hexadecimal one, digits, a decimal point and digits, and an exponent with {@code e} or, for a
 * hexadecimal numeral, {@code p}), at most {@value #MAX_LENGTH} bytes, and converts it. The bytes
 * it took are read even if they are no numeral; the first byte that does not fit is not.
 */
public class NumberTokenizer extends AbstractTokenizer<Number> {

  /** As Lua's {@code L_MAXLENNUM}: a longer numeral fails. */
  static final int MAX_LENGTH = 200;

  private enum State {
    SPACE, SIGN, LEADING_ZERO, HEX_MARK, INTEGER, FRACTION, EXPONENT_MARK, EXPONENT_SIGN,
    EXPONENT
  }

  private State state;
  private boolean hex;
  private int digits;
  private boolean tooLong;

  public NumberTokenizer(ByteBuffer byteBuffer) {
    super(byteBuffer);
  }

  @Override
  protected void reset() {
    state = State.SPACE;
    hex = false;
    digits = 0;
    tooLong = false;
  }

  private static boolean isSpace(byte b) {
    // as C's isspace
    return b == ' ' || (b >= '\t' && b <= '\r');
  }

  private static boolean isDigit(byte b) {
    return b >= '0' && b <= '9';
  }

  private static boolean isHexDigit(byte b) {
    return isDigit(b) || (b >= 'a' && b <= 'f') || (b >= 'A' && b <= 'F');
  }

  /** Takes {@code b} into the numeral; {@code false} if it is too long for that. */
  private boolean take(byte b) {
    if (output.size() >= MAX_LENGTH) {
      tooLong = true;
      return false;
    }
    output.write(b);
    return true;
  }

  @Override
  protected boolean handleBytes(byte[] buf, int from, int to) {
    for (int i = from; i < to; i++) {
      if (!handleByte(buf[i])) {
        return false;
      }
    }
    return true;
  }

  private boolean handleByte(byte b) {
    while (true) {
      switch (state) {
        case SPACE:
          if (isSpace(b)) {
            skip++;
            return true;
          }
          state = State.SIGN;
          continue;
        case SIGN:
          state = State.LEADING_ZERO;
          if (b == '-' || b == '+') {
            return take(b);
          }
          continue;
        case LEADING_ZERO:
          if (b == '0') {
            state = State.HEX_MARK;
            return take(b);
          }
          state = State.INTEGER;
          continue;
        case HEX_MARK:
          state = State.INTEGER;
          if (b == 'x' || b == 'X') {
            hex = true;
            return take(b);
          }
          digits = 1; // the leading '0'
          continue;
        case INTEGER:
          if (hex ? isHexDigit(b) : isDigit(b)) {
            digits++;
            return take(b);
          }
          if (b == '.') {
            state = State.FRACTION;
            return take(b);
          }
          state = State.EXPONENT_MARK;
          continue;
        case FRACTION:
          if (hex ? isHexDigit(b) : isDigit(b)) {
            digits++;
            return take(b);
          }
          state = State.EXPONENT_MARK;
          continue;
        case EXPONENT_MARK:
          if (digits > 0 && (hex ? b == 'p' || b == 'P' : b == 'e' || b == 'E')) {
            state = State.EXPONENT_SIGN;
            return take(b);
          }
          return false;
        case EXPONENT_SIGN:
          state = State.EXPONENT;
          if (b == '-' || b == '+') {
            return take(b);
          }
          continue;
        case EXPONENT:
          return isDigit(b) && take(b);
        default:
          throw new IllegalStateException("Unknown state: " + state);
      }
    }
  }

  @Override
  protected Number toResult() {
    return tooLong ? null : Conversions.numericalValueOf(ByteString.of(output));
  }

}
