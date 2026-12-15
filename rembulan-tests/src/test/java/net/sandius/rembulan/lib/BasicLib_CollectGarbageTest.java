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
import net.sandius.rembulan.testenv.TestBase;

/**
 * {@code collectgarbage} (#63): the JVM manages the memory, so Rembulan can do none of what its
 * options mean; every call raises an error that says so.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class BasicLib_CollectGarbageTest extends TestBase {

  private static final String MESSAGE = "collectgarbage is not supported: the JVM manages the memory";

  @Test
  public void test_every_call_raises_the_error() throws Exception {
    for (String args : new String[] {"", "nil", "'collect'", "'count'", "'step'", "'step', 100", "'stop'",
        "'restart'", "'isrunning'", "'setpause', 100", "'setstepmul', 200", "'x'", "1", "{}"}) {
      assertThat(run("return pcall(collectgarbage" + (args.isEmpty() ? "" : ", " + args) + ")"))
          .as(args).containsExactly(false, MESSAGE);
    }
  }

  @Test
  public void test_the_error_has_the_position_of_the_call() throws Exception {
    assertThat(run("return pcall(function()\n  collectgarbage('count')\nend)"))
        .containsExactly(false, "LuaProgramChunk:2: " + MESSAGE);
  }

}
