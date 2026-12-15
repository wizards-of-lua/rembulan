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
import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.Variable;
import net.sandius.rembulan.compiler.CompilerChunkLoader;
import net.sandius.rembulan.env.RuntimeEnvironments;
import net.sandius.rembulan.exec.DirectCallExecutor;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.load.ChunkLoader;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.testenv.TestBase;

/**
 * A chunk is bytes, as in Lua 5.3 (#72): {@code load}, {@code loadfile} and {@code dofile} keep
 * the bytes of a string literal, also those that are not valid UTF-8. The expected values are
 * PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class BasicLib_LoadBytesTest extends TestBase {

  /** Runs the program with a loader: {@code load}, {@code loadfile} and {@code dofile} need it. */
  private Object[] runWithLoad(String program, Object... args) throws Exception {
    StateContext state = StateContexts.newDefaultInstance();
    ChunkLoader loader = CompilerChunkLoader.of("LoadBytesTest");
    Table env = StandardLibrary.in(RuntimeEnvironments.system()).withLoader(loader)
        .installInto(state);
    LuaFunction main = loader.loadTextChunk(new Variable(env), "test", program);
    return DirectCallExecutor.newExecutor().call(state, main, args);
  }

  @Test
  public void test_load__a_literal_keeps_bytes_that_are_no_utf8() throws Exception {
    Object[] actual = runWithLoad(
        "local s = load('return \"' .. string.char(200, 255, 65) .. '\"')()\n"
        + "return #s, s:byte(1, -1)");
    assertThat(actual).containsExactly(3L, 200L, 255L, 65L);
  }

  @Test
  public void test_load__a_long_bracket_keeps_its_bytes() throws Exception {
    Object[] actual = runWithLoad(
        "local s = load('return [[' .. string.char(0, 128, 255) .. ']]')()\n"
        + "return #s, s:byte(1, -1)");
    assertThat(actual).containsExactly(3L, 0L, 128L, 255L);
  }

  @Test
  public void test_load__utf8_stays_utf8() throws Exception {
    Object[] actual = runWithLoad(
        "local s = load('return \"' .. string.char(0xC3, 0xA4) .. '\"')()\n"
        + "return #s, s:byte(1, -1)");
    assertThat(actual).containsExactly(2L, 0xC3L, 0xA4L);
  }

  @Test
  public void test_loadfile_and_dofile__keep_the_bytes() throws Exception {
    Path path = createTempBinaryFile(
        new byte[] {'r', 'e', 't', 'u', 'r', 'n', ' ', '\'', (byte) 0x80, (byte) 0xFE, '\''});
    Object[] actual = runWithLoad("local a, b = loadfile(...)(), dofile(...)\n"
        + "return b == a, #a, a:byte(1, -1)", path.toString());
    assertThat(actual).containsExactly(true, 2L, 0x80L, 0xFEL);
  }

  @Test
  public void test_a_java_string_chunk_is_its_utf8_bytes() throws Exception {
    // the host's chunk text (here the test program) is a Java string: its UTF-8 bytes
    Object[] actual = run("local s = 'ä€' return #s, s:byte(1, -1)");
    assertThat(actual).containsExactly(5L, 0xC3L, 0xA4L, 0xE2L, 0x82L, 0xACL);
  }

  @Test
  public void test_a_syntax_error_quotes_the_text() throws Exception {
    // the token in the message is text again, not one character per byte
    Object[] actual = runWithLoad("return select(2, load('return \"ä\\\\300\"'))");
    assertThat(String.valueOf(actual[0])).endsWith("near '\"ä\\300\"'");
  }

}
