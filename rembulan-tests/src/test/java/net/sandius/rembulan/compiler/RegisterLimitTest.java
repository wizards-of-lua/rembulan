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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Map;

import org.junit.Test;

import net.sandius.rembulan.Variable;
import net.sandius.rembulan.compiler.gen.asm.ASMBytecodeEmitter;
import net.sandius.rembulan.impl.DefaultTable;
import net.sandius.rembulan.load.LoaderException;
import net.sandius.rembulan.parser.ParseException;
import net.sandius.rembulan.util.ByteVector;

/**
 * A function that needs more registers or upvalues than a JVM method can take as parameters is
 * a compile error that names it, not a {@code ClassFormatError} when its class is loaded; and
 * every function the compiler accepts loads. With debug hooks, locals keep their registers until
 * the end of their block, so a function needs more.
 */
public class RegisterLimitTest {

  private static final CompilerSettings NORMAL = CompilerSettings.defaultSettings();
  private static final CompilerSettings DEBUG = NORMAL.withDebugHooks(true);

  /** Loads the classes of a compiled chunk. */
  private static final class Loader extends ClassLoader {
    Loader() {
      super(RegisterLimitTest.class.getClassLoader());
    }

    Class<?> define(String name, byte[] bytes) {
      return defineClass(name, bytes, 0, bytes.length);
    }
  }

  /**
   * {@code n} locals, each used after all are declared (so all are in use at once, also without
   * debug hooks); in the main chunk or in a local function {@code f}; a vararg function if
   * {@code vararg} (a main chunk is one if it uses {@code ...}).
   */
  private static String locals(int n, boolean inFunction, boolean vararg) {
    StringBuilder sb = new StringBuilder();
    sb.append(inFunction ? (vararg ? "local function f(...)\n" : "local function f()\n") : "")
        .append(vararg ? "local t = {...}\n" : "local t = {}\n");
    for (int i = 1; i <= n; i++) {
      sb.append("local v").append(i).append(" = {}\n");
    }
    for (int i = 1; i <= n; i++) {
      sb.append("t[").append(i).append("] = v").append(i).append("\n");
    }
    sb.append("return t\n").append(inFunction ? "end\nreturn f()\n" : "");
    return sb.toString();
  }

  /**
   * Compiles and loads a chunk; returns null if it loads, else the compile error's message.
   * Fails on a {@code ClassFormatError}. {@code maxSlots[0]} gets the most parameter slots of a
   * method of its classes.
   */
  private static String load(String program, CompilerSettings settings, int[] maxSlots)
      throws Exception {
    CompiledModule m;
    try {
      m = new LuaCompiler(settings).compile(program, "limit.lua", "RegisterLimitTest_chunk");
    } catch (ParseException ex) {
      return ex.getMessage();
    }
    Loader loader = new Loader();
    try {
      for (Map.Entry<String, ByteVector> e : m.classMap().entrySet()) {
        loader.define(e.getKey(), e.getValue().copyToNewArray());
      }
      for (String name : m.classMap().keySet()) {
        for (Method method : Class.forName(name, true, loader).getDeclaredMethods()) {
          int slots = method.getParameterCount() + (Modifier.isStatic(method.getModifiers()) ? 0 : 1);
          maxSlots[0] = Math.max(maxSlots[0], slots);
        }
      }
    } catch (ClassFormatError | VerifyError ex) {
      fail("compiled, but does not load: " + ex);
    }
    return null;
  }

  /**
   * More locals, one at a time: they load up to the most parameter slots a JVM method may have
   * (255), the next one is a compile error with one register too many.
   */
  private static void limitIsTheJvms(CompilerSettings settings, boolean inFunction,
      boolean vararg, String start) throws Exception {
    int limit = -1;
    String rejected = null;
    int lastSlots = -1;
    for (int n = 235; n <= 262; n++) {
      int[] slots = {0};
      String error = load(locals(n, inFunction, vararg), settings, slots);
      if (error == null) {
        assertNull("loads after a rejected count of locals: " + n, rejected);
        limit = n;
        lastSlots = slots[0];
      } else {
        assertTrue(error, error.startsWith(start));
        if (rejected == null) {
          rejected = error;
        }
      }
    }
    assertTrue("none loaded", limit > 0);
    assertNotNull("none rejected", rejected);
    assertEquals("the last locals that load use all parameter slots", 255, lastSlots);
    int max = ASMBytecodeEmitter.maxRegisters(vararg);
    assertTrue(rejected, rejected.contains("(" + (max + 1) + " registers, limit is " + max + ")"));
    assertTrue(rejected, rejected.endsWith(": move some of them into a table"));
  }

  @Test
  public void a_main_chunk_loads_up_to_the_jvms_limit_then_it_is_a_compile_error() throws Exception {
    limitIsTheJvms(NORMAL, false, false, "too many local variables in the main chunk (");
    limitIsTheJvms(NORMAL, false, true, "too many local variables in the main chunk (");
  }

  @Test
  public void b_a_function_loads_up_to_the_jvms_limit_then_it_is_a_compile_error() throws Exception {
    limitIsTheJvms(NORMAL, true, false, "too many local variables in function 'f' (line 1) (");
    limitIsTheJvms(NORMAL, true, true, "too many local variables in function 'f' (line 1) (");
  }

  @Test
  public void c_with_debug_hooks_the_same_limit_and_the_message_says_debugging() throws Exception {
    limitIsTheJvms(DEBUG, false, false, "too many local variables in the main chunk for debugging (");
    limitIsTheJvms(DEBUG, false, true, "too many local variables in the main chunk for debugging (");
    limitIsTheJvms(DEBUG, true, false,
        "too many local variables in function 'f' (line 1) for debugging (");
    limitIsTheJvms(DEBUG, true, true,
        "too many local variables in function 'f' (line 1) for debugging (");
  }

  @Test
  public void d_locals_no_longer_used_count_only_with_debug_hooks() throws Exception {
    StringBuilder sb = new StringBuilder();
    for (int i = 1; i <= 300; i++) {
      sb.append("local v").append(i).append(" = {}\n");
    }
    sb.append("return 1\n");
    assertNull(load(sb.toString(), NORMAL, new int[1]));
    String error = load(sb.toString(), DEBUG, new int[1]);
    assertNotNull(error);
    assertTrue(error, error.startsWith("too many local variables in the main chunk for debugging ("));
  }

  @Test
  public void e_the_loader_reports_the_line_where_the_function_needs_too_many() throws Exception {
    // a module: M.big has 300 locals, one per line from line 4 (line 1: "local M = {}")
    StringBuilder sb = new StringBuilder("local M = {}\nfunction M.big()\n  local t = {}\n");
    for (int i = 1; i <= 300; i++) {
      sb.append("  local v").append(i).append(" = {}\n");
    }
    sb.append("  return t\nend\nreturn M\n");
    try {
      CompilerChunkLoader.of(DEBUG, "RegisterLimitTest_e")
          .loadTextChunk(new Variable(DefaultTable.factory().newTable()), "big.lua", sb.toString());
      fail("loaded");
    } catch (LoaderException ex) {
      String message = ex.getLuaStyleErrorMessage();
      assertFalse(ex.isPartialInputError());
      // register 253 (the limit 252 of a function, plus one) is first needed by a local in
      // line 3 + 252 - 1: t and v1..v251 fill registers 1..252 (t: line 3, v<i>: line 3 + i)
      assertTrue(message, message.startsWith("big.lua:" + (3 + 252 - 1 + 1) + ": too many local variables "
          + "in function 'M.big' (line 2) for debugging (301 registers, limit is 252)"));
    }
  }

  @Test
  public void f_too_many_upvalues_is_a_compile_error() throws Exception {
    // inner uses 150 locals of the main chunk and 150 of outer: 300 upvalues
    StringBuilder sb = new StringBuilder();
    for (int i = 1; i <= 150; i++) {
      sb.append("local a").append(i).append(" = {}\n");
    }
    sb.append("local function outer()\n");
    for (int i = 1; i <= 150; i++) {
      sb.append("  local b").append(i).append(" = {}\n");
    }
    int innerLine = 150 + 1 + 150 + 1;
    sb.append("  local function inner()\n    local t = {}\n");
    for (int i = 1; i <= 150; i++) {
      sb.append("    t[").append(i).append("] = a").append(i).append("\n");
      sb.append("    t[").append(150 + i).append("] = b").append(i).append("\n");
    }
    sb.append("    return t\n  end\n  return inner\nend\nreturn outer()\n");
    String normal = load(sb.toString(), NORMAL, new int[1]);
    assertEquals("too many upvalues in function 'inner' (line " + innerLine + ") (300, limit is 254)"
        + ": move some of the local variables it uses from outside into a table", normal);
    String debug = load(sb.toString(), DEBUG, new int[1]);
    assertNotNull(debug);
    assertTrue(debug, debug.startsWith("too many upvalues in function 'inner' (line " + innerLine
        + ") for debugging ("));
  }
}
