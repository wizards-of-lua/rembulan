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

public class LineTokenizer extends AbstractTokenizer<ByteString> {

  private boolean returnEol;

  public LineTokenizer(ByteBuffer byteBuffer) {
    this(byteBuffer, false);
  }

  public LineTokenizer(ByteBuffer byteBuffer, boolean returnEol) {
    super(byteBuffer);
    this.returnEol = returnEol;
  }

  @Override
  protected void reset() {}

  @Override
  protected boolean handleByte(byte b) {
    if (b == LINE_FEED) {
      if (returnEol) {
        output.write(b);
      } else {
        skip++;
      }
      return false;
    } else {
      output.write(b);
    }
    return true;
  }

  @Override
  protected boolean handleBytes(byte[] buf, int from, int to) {
    for (int i = from; i < to; i++) {
      if (buf[i] == LINE_FEED) {
        output.write(buf, from, i - from);
        if (returnEol) {
          output.write(LINE_FEED);
        } else {
          skip++;
        }
        return false;
      }
    }
    output.write(buf, from, to - from);
    return true;
  }

  @Override
  protected ByteString toResult() {
    return ByteString.of(output);
  }

}
