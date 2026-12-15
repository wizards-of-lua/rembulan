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

import java.util.Arrays;
import java.util.BitSet;

import org.junit.Assume;
import org.junit.Test;

import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.Variable;
import net.sandius.rembulan.env.RuntimeEnvironments;
import net.sandius.rembulan.exec.DirectCallExecutor;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.lib.StandardLibrary;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.runtime.SchedulingContext;

/**
 * What the debug hooks cost: the same programs compiled without and with them, run without a
 * debugger and with one that has a breakpoint that never matches. Runs only with BENCH=1.
 */
public class DebugHooksBenchTest {

  private static final String[][] PROGRAMS = {
      {"one-line loop", "local s = 0 for i = 1, 3000000 do s = s + i % 7 end return s"},
      {"multi-line loop", String.join("\n",
          "local s = 0",
          "for i = 1, 1000000 do",
          "  local a = i * 2",
          "  local b = a % 13",
          "  if b > 6 then",
          "    s = s + b",
          "  else",
          "    s = s - 1",
          "  end",
          "end",
          "return s")},
      {"recursive calls", String.join("\n",
          "local function fib(n)",
          "  if n < 2 then return n end",
          "  return fib(n - 1) + fib(n - 2)",
          "end",
          "return fib(27)")},
      {"tables and strings", String.join("\n",
          "local t = {}",
          "for i = 1, 200000 do",
          "  t[#t + 1] = tostring(i)",
          "end",
          "local n = 0",
          "for _, v in ipairs(t) do",
          "  n = n + #v",
          "end",
          "return n")},
  };

  /** No debugger: the default (empty) line hook. */
  static class Plain implements SchedulingContext {
    @Override public void registerTicks(int ticks) {}
    @Override public boolean shouldPause() { return false; }
  }

  /** A debugger with one breakpoint in another chunk: a bit test per line, never a match. */
  static class Watching implements SchedulingContext {
    final BitSet lines = new BitSet();
    final String chunk = "other.lua";
    boolean pause;
    Watching() { lines.set(1, 20); }
    @Override public void registerTicks(int ticks) {}
    @Override public void lineHook(String chunkName, int line, int depth) {
      if (lines.get(line) && chunk.equals(chunkName)) {
        pause = true;
      }
    }
    @Override public boolean shouldPause() { return pause; }
  }

  private static double medianMs(String program, boolean hooks, SchedulingContext sc)
      throws Exception {
    StateContext state = StateContexts.newDefaultInstance();
    Table env = StandardLibrary.in(RuntimeEnvironments.system()).installInto(state);
    CompilerSettings settings = CompilerSettings.defaultSettings().withDebugHooks(hooks);
    LuaFunction main = CompilerChunkLoader.of(settings, "Bench" + (hooks ? "D" : "N"))
        .loadTextChunk(new Variable(env), "bench.lua", program);
    DirectCallExecutor executor = DirectCallExecutor.newExecutor(() -> sc);
    for (int i = 0; i < 8; i++) {
      executor.call(state, main);
    }
    double[] ms = new double[15];
    for (int i = 0; i < ms.length; i++) {
      long t0 = System.nanoTime();
      executor.call(state, main);
      ms[i] = (System.nanoTime() - t0) / 1e6;
    }
    Arrays.sort(ms);
    return ms[ms.length / 2];
  }

  @Test
  public void bench() throws Exception {
    Assume.assumeTrue("1".equals(System.getenv("BENCH")));
    for (int round = 1; round <= 2; round++) {
      for (String[] p : PROGRAMS) {
        double plain = medianMs(p[1], false, new Plain());
        double hooks = medianMs(p[1], true, new Plain());
        System.out.printf("round %d  %-20s plain %7.1f ms  debug compile %7.1f ms (%+5.0f%%)%n",
            round, p[0], plain, hooks, (hooks / plain - 1) * 100);
      }
    }
  }

}
