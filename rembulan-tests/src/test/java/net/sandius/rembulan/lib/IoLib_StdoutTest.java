package net.sandius.rembulan.lib;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;
import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.Variable;
import net.sandius.rembulan.compiler.CompilerChunkLoader;
import net.sandius.rembulan.env.RuntimeEnvironment;
import net.sandius.rembulan.env.RuntimeEnvironments;
import net.sandius.rembulan.exec.DirectCallExecutor;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.testenv.TestBase;

/**
 * {@code io.stdout} and {@code io.stderr} write to the host's streams, which may buffer, as
 * {@code System.out} does: their {@code flush} must reach those streams (#73).
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class IoLib_StdoutTest extends TestBase {

  private final ByteArrayOutputStream stdout = new ByteArrayOutputStream();
  private final ByteArrayOutputStream stderr = new ByteArrayOutputStream();
  private StateContext state;
  private Table env;

  private void install() {
    RuntimeEnvironment runtimeEnvironment = RuntimeEnvironments.system(System.in,
        new BufferedOutputStream(stdout), new BufferedOutputStream(stderr));
    state = StateContexts.newDefaultInstance();
    env = StandardLibrary.in(runtimeEnvironment).installInto(state);
    IoLib.installInto(state, env, runtimeEnvironment);
  }

  private Object[] exec(String program) throws Exception {
    LuaFunction main = CompilerChunkLoader.of("StdoutTest")
        .loadTextChunk(new Variable(env), "StdoutTest", program);
    return DirectCallExecutor.newExecutor().call(state, main);
  }

  private static String text(ByteArrayOutputStream stream) {
    return new String(stream.toByteArray(), StandardCharsets.UTF_8);
  }

  @Test
  public void test_file_flush__writes_out_what_standard_output_buffers() throws Exception {
    // Given:
    install();
    exec("io.stdout:write('hello')");
    assertThat(text(stdout)).isEmpty();

    // When:
    Object[] actual = exec("return io.stdout:flush()");

    // Then:
    assertThat(actual).isEqualTo(new Object[] {true});
    assertThat(text(stdout)).isEqualTo("hello");
  }

  @Test
  public void test_io_flush__flushes_the_default_output() throws Exception {
    // Given:
    install();

    // When:
    exec("io.write('a', 1, '\\n', 2.5) io.flush()");

    // Then:
    assertThat(text(stdout)).isEqualTo("a1\n2.5");
  }

  @Test
  public void test_file_flush__writes_out_what_standard_error_buffers() throws Exception {
    // Given:
    install();

    // When:
    exec("io.stderr:write('error') io.stderr:flush()");

    // Then:
    assertThat(text(stderr)).isEqualTo("error");
    assertThat(text(stdout)).isEmpty();
  }

}
