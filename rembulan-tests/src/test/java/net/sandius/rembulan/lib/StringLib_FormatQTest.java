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
 * {@code string.format('%q', s)} must give a literal that Lua reads back as {@code s}. A backslash
 * came out as {@code \x0c}, a form feed, and every other byte written as a hex escape got the
 * wrong high digit: the escape took bits 8 to 11 of the byte instead of bits 4 to 7. Bytes from
 * 0x80 up were decoded as text first, so that 0x80 became the decimal escape {@code \8364}, which
 * Lua refuses as too large.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class StringLib_FormatQTest extends TestBase {

  /** Runs the program with {@code load}, which needs a chunk loader. */
  private Object[] runWithLoad(String program) throws Exception {
    StateContext state = StateContexts.newDefaultInstance();
    ChunkLoader loader = CompilerChunkLoader.of("FormatQTest");
    Table env = StandardLibrary.in(RuntimeEnvironments.system()).withLoader(loader)
        .installInto(state);
    LuaFunction main = loader.loadTextChunk(new Variable(env), "test", program);
    return DirectCallExecutor.newExecutor().call(state, main);
  }

  @Test
  public void test_backslash_is_escaped_with_a_backslash() throws Exception {
    Object[] actual = run("return string.format('%q', 'a\\\\b')");
    assertThat(actual).isEqualTo(new Object[] {"\"a\\\\b\""});
  }

  @Test
  public void test_every_byte_reads_back() throws Exception {
    Object[] actual = runWithLoad(""
        + "local bytes = {}\n"
        + "for i = 0, 255 do bytes[#bytes + 1] = string.char(i) end\n"
        + "local s = table.concat(bytes)\n"
        + "local chunk, err = load('return ' .. string.format('%q', s))\n"
        + "if not chunk then return err end\n"
        + "local back = chunk()\n"
        + "for i = 1, #s do\n"
        + "  if back:byte(i) ~= s:byte(i) then return i - 1 end\n"
        + "end\n"
        + "return #back");
    assertThat(actual).isEqualTo(new Object[] {256L});
  }

  @Test
  public void test_control_characters_as_decimal_escapes() throws Exception {
    // as Lua 5.3 (#71): the shortest decimal escape, three digits if a digit follows
    Object[] actual = run("return string.format('%q', 'a\\r\\0001\\0x\\127\\t9\\31')");
    assertThat(actual).isEqualTo(new Object[] {"\"a\\13\\0001\\0x\\127\\0099\\31\""});
  }

  @Test
  public void test_newline_quote_and_backslash_after_a_backslash() throws Exception {
    Object[] actual = run("return string.format('%q', 'a\\n\"\\\\b')");
    assertThat(actual).isEqualTo(new Object[] {"\"a\\\n\\\"\\\\b\""});
  }

  @Test
  public void test_bytes_from_128_as_they_are() throws Exception {
    Object[] actual = run("return string.format('%q', '\\200\\255') == '\"\\200\\255\"'");
    assertThat(actual).isEqualTo(new Object[] {true});
  }

  @Test
  public void test_numbers_as_literals() throws Exception {
    // as Lua 5.3: floats as C's %a, the minimum integer in hexadecimal
    Object[] actual = run("return string.format('%q %q %q %q %q %q %q %q', 1, -7, 1.5, -0.0, "
        + "0.1, math.mininteger, 5e-324, 1/0)");
    assertThat(actual).isEqualTo(new Object[] {"1 -7 0x1.8p+0 -0x0p+0 0x1.999999999999ap-4 "
        + "0x8000000000000000 0x0.0000000000001p-1022 inf"});
  }

  @Test
  public void test_numbers_read_back() throws Exception {
    Object[] actual = runWithLoad(""
        + "for _, v in ipairs({1, -7, 1.5, -0.0, 0.1, 1/3, 2^63, 5e-324, math.mininteger,\n"
        + "    math.maxinteger, 1.7976931348623157e308}) do\n"
        + "  local back = load('return ' .. string.format('%q', v))()\n"
        + "  if back ~= v or math.type(back) ~= math.type(v) or 1/back ~= 1/v then\n"
        + "    return string.format('%q', v)\n"
        + "  end\n"
        + "end\n"
        + "return 'ok'");
    assertThat(actual).isEqualTo(new Object[] {"ok"});
  }
}
