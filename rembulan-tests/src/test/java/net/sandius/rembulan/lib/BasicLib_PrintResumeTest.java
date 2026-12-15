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

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.Variable;
import net.sandius.rembulan.compiler.CompilerChunkLoader;
import net.sandius.rembulan.env.RuntimeEnvironments;
import net.sandius.rembulan.exec.CallException;
import net.sandius.rembulan.exec.CallPausedException;
import net.sandius.rembulan.exec.Continuation;
import net.sandius.rembulan.exec.DirectCallExecutor;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.runtime.AbstractFunction0;
import net.sandius.rembulan.runtime.ExecutionContext;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.runtime.ResolvedControlThrowable;
import net.sandius.rembulan.runtime.UnresolvedControlThrowable;
import net.sandius.rembulan.testenv.TestBase;

/**
 * {@code print} converts its arguments with {@code tostring}, whose {@code __tostring} metamethod
 * may yield or be paused by the host: after the resume, {@code print} must write the string the
 * suspended call returned and go on with the arguments after it (#76).
 */
public class BasicLib_PrintResumeTest extends TestBase {

  /** A function that pauses the call unconditionally, as a host's scheduler may. */
  static class Pause extends AbstractFunction0 {
    @Override
    public void invoke(ExecutionContext context) throws ResolvedControlThrowable {
      try {
        context.pause();
      } catch (UnresolvedControlThrowable ct) {
        throw ct.resolve(this, null);
      }
      resume(context, null);
    }

    @Override
    public void resume(ExecutionContext context, Object suspendedState) {
      context.getReturnBuffer().setTo();
    }
  }

  private final ByteArrayOutputStream stdout = new ByteArrayOutputStream();
  private StateContext state;
  private Table env;

  private void install() {
    state = StateContexts.newDefaultInstance();
    env = StandardLibrary.in(RuntimeEnvironments.system()).installInto(state);
    env.rawset("print", BasicLib.print(stdout, env));
    env.rawset("pause", new Pause());
  }

  private LuaFunction load(String program) throws Exception {
    return CompilerChunkLoader.of("PrintResumeTest")
        .loadTextChunk(new Variable(env), "PrintResumeTest", program);
  }

  /** Runs the program, resuming it after each pause; returns how often it paused. */
  private int runWithPauses(String program) throws Exception {
    DirectCallExecutor executor = DirectCallExecutor.newExecutor();
    int pauses = 0;
    Continuation continuation = null;
    while (true) {
      try {
        if (continuation == null) {
          executor.call(state, load(program));
        } else {
          executor.resume(continuation);
        }
        return pauses;
      } catch (CallPausedException ex) {
        pauses++;
        continuation = ex.getContinuation();
      }
    }
  }

  private String output() {
    return new String(stdout.toByteArray(), StandardCharsets.UTF_8);
  }

  @Test
  public void test_print__writes_an_argument_whose_tostring_yields() throws Exception {
    // Given:
    install();
    String program = "local t = setmetatable({}, { __tostring = function() coroutine.yield() return 'T' end })\n"
        + "local co = coroutine.wrap(function() print('a', t, 'b') end)\n"
        + "co()\n"
        + "co()\n";

    // When:
    runWithPauses(program);

    // Then:
    assertThat(output()).isEqualTo("a\tT\tb\n");
  }

  @Test
  public void test_print__writes_an_argument_whose_tostring_the_host_pauses() throws Exception {
    // Given:
    install();
    String program = "local t = setmetatable({}, { __tostring = function() pause() return 'T' end })\n"
        + "print('a', t, 'b')\n";

    // When:
    int pauses = runWithPauses(program);

    // Then:
    assertThat(pauses).isEqualTo(1);
    assertThat(output()).isEqualTo("a\tT\tb\n");
  }

  @Test
  public void test_print__writes_every_argument_when_several_pause() throws Exception {
    // Given:
    install();
    String program = "local function p(s) return setmetatable({}, { __tostring = function() pause() return s end }) end\n"
        + "print(p('x'), 'y', p('z'))\n"
        + "print(p('only'))\n"
        + "print()\n";

    // When:
    int pauses = runWithPauses(program);

    // Then:
    assertThat(pauses).isEqualTo(3);
    assertThat(output()).isEqualTo("x\ty\tz\nonly\n\n");
  }

  @Test
  public void test_print__fails_when_tostring_returns_no_string_after_a_pause() throws Exception {
    // Given:
    install();
    String program = "local t = setmetatable({}, { __tostring = function() pause() return {} end })\n"
        + "print('a', t)\n";

    // When:
    Throwable actual = catchThrowable(() -> runWithPauses(program));

    // Then:
    assertThat(actual).isInstanceOf(CallException.class);
    assertThat(actual.getCause()).hasMessageContaining("'tostring' must return a string to 'print'");
  }
}
