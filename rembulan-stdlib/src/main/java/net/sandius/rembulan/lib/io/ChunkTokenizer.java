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

public class ChunkTokenizer extends AbstractTokenizer<ByteString> {

  private long length;
  private long count;
  private boolean peeked;

  public ChunkTokenizer(ByteBuffer byteBuffer) {
    super(byteBuffer);
  }

  public void setLength(long length) {
    this.length = length;
  }

  @Override
  protected void reset() {
    count = 0;
    peeked = false;
  }

  @Override
  protected boolean handleByte(byte b) {
    if (length <= 0) {
      // read(0) only tests for the end of the file, so the byte stays unread
      peeked = true;
      return false;
    }
    output.write(b);
    count++;
    return count < length;
  }

  @Override
  protected boolean handleBytes(byte[] buf, int from, int to) {
    if (length <= 0) {
      // read(0) only tests for the end of the file, so the byte stays unread
      peeked = true;
      return false;
    }
    int n = (int) Math.min(to - from, length - count);
    output.write(buf, from, n);
    count += n;
    return count < length;
  }

  @Override
  protected boolean hasResult() {
    return super.hasResult() || peeked;
  }

  @Override
  protected ByteString toResult() {
    return ByteString.of(output);
  }

}
