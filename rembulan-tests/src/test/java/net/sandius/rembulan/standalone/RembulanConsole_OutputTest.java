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

package net.sandius.rembulan.standalone;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.Test;

/**
 * The standalone console writes all that a script wrote to standard output and standard error,
 * also after the last newline, as C's {@code exit} flushes them (#73).
 */
public class RembulanConsole_OutputTest {

  @Test
  public void test_output_after_the_last_newline_is_written() throws Exception {
    ConsoleProcess actual = ConsoleProcess
        .runScript("io.write('x\\n', string.rep('a', 2000)) io.stderr:write('err')");
    assertThat(actual.status).isEqualTo(0);
    assertThat(actual.out).isEqualTo("x\n" + repeat('a', 2000));
    assertThat(actual.err).isEqualTo("err");
  }

  @Test
  public void test_output_before_os_exit_is_written() throws Exception {
    ConsoleProcess actual =
        ConsoleProcess.runScript("io.write('out') io.stderr:write('err') os.exit(3)");
    assertThat(actual.status).isEqualTo(3);
    assertThat(actual.out).isEqualTo("out");
    assertThat(actual.err).isEqualTo("err");
  }

  private static String repeat(char c, int n) {
    StringBuilder bld = new StringBuilder(n);
    for (int i = 0; i < n; i++) {
      bld.append(c);
    }
    return bld.toString();
  }

}
