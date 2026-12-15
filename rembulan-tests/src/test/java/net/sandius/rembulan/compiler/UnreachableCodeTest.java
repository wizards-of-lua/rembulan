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

package net.sandius.rembulan.compiler;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

import net.sandius.rembulan.Variable;
import net.sandius.rembulan.impl.DefaultTable;
import net.sandius.rembulan.load.LoaderException;
import net.sandius.rembulan.testenv.TestBase;

/**
 * Code that can never run still compiles, also with {@code and}/{@code or} in it, as in PUC-Lua
 * 5.3.6 (#62).
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class UnreachableCodeTest extends TestBase {

  /** Compiles {@code source} as chunk "t"; fails with the compiler's message if it doesn't. */
  private static void compiles(String source) {
    try {
      CompilerChunkLoader.of("UnreachableCodeTest")
          .loadTextChunk(new Variable(new DefaultTable()), "t", source);
    }
    catch (LoaderException ex) {
      throw new AssertionError("doesn't compile: " + source + ": " + ex.getLuaStyleErrorMessage());
    }
  }

  @Test
  public void test_and_or_in_an_expression() {
    compiles("do return end local x = a and b");
    compiles("do return end local x = a or b");
    compiles("do return end local x = (a or b)");
    compiles("do return end local x = a and b or d");
    compiles("do return end print(a and (b or c) or d)");
  }

  @Test
  public void test_and_or_in_a_condition() {
    compiles("do return end if a and b then end");
    compiles("do return end while a or b do end");
    compiles("do return end repeat until a and b");
  }

  @Test
  public void test_after_a_return_in_a_function() {
    compiles("local function f(a, b) do return 1 end return a and b end");
  }

  @Test
  public void test_after_a_goto() {
    compiles("goto done local x = a and b ::done::");
  }

  @Test
  public void test_reachable_code_runs() throws Exception {
    assertThat(run("local a, b = 1, 2; do return a and b end; return a or b")).containsExactly(2L);
    assertThat(run("local a = nil; if a then return 1 end; do return a or 3 end; local x = a and a"))
        .containsExactly(3L);
  }

}
