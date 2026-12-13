package net.sandius.rembulan.lib;

import java.nio.file.Path;
import org.junit.Test;
import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.Variable;
import net.sandius.rembulan.compiler.CompilerChunkLoader;
import net.sandius.rembulan.env.RuntimeEnvironments;
import net.sandius.rembulan.exec.DirectCallExecutor;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.testenv.TestBase;

/**
 * A yield in the chunk that {@code dofile} runs reaches the coroutine, and {@code dofile} returns
 * the chunk's results once it has run to its end. The expected values are PUC-Lua 5.3.6's.
 */
public class BasicLib_DoFileYieldTest extends TestBase {

  /** Runs the program with the standard library and a chunk loader, which dofile needs. */
  private Object[] runWithLoader(String program) throws Exception {
    StateContext state = StateContexts.newDefaultInstance();
    Table env = StandardLibrary.in(RuntimeEnvironments.system())
        .withLoader(CompilerChunkLoader.of("DoFileYieldTest_load"))
        .installInto(state);
    LuaFunction main = CompilerChunkLoader.of("DoFileYieldTest")
        .loadTextChunk(new Variable(env), "test", program);
    return DirectCallExecutor.newExecutor().call(state, main);
  }

  private static String quoted(Path path) {
    return "'" + path.toString().replace("\\", "\\\\") + "'";
  }

  @Test
  public void test_dofile__passes_a_yield_of_the_chunk_on_to_the_coroutine() throws Exception {
    // Given:
    Path file = createTempFile("local x = coroutine.yield('y1')\nreturn 'done', x\n");
    String program = "local co = coroutine.create(function() return dofile(" + quoted(file) + ") end)\n"
        + "local ok1, a = coroutine.resume(co)\n"
        + "local ok2, b, c = coroutine.resume(co, 'X')\n"
        + "return ok1, a, ok2, b, c, coroutine.status(co)\n";

    // When:
    Object[] actual = runWithLoader(program);

    // Then:
    assertThat(actual).containsExactly(true, "y1", true, "done", "X", "dead");
  }

  @Test
  public void test_dofile__returns_the_results_of_a_chunk_that_yields_several_times() throws Exception {
    // Given:
    Path file = createTempFile(
        "local n = 0\nfor i = 1, 3 do n = n + coroutine.yield(i) end\nreturn n\n");
    String program = "local co = coroutine.wrap(function() return dofile(" + quoted(file) + ") end)\n"
        + "return co(), co(10), co(20), co(30)\n";

    // When:
    Object[] actual = runWithLoader(program);

    // Then:
    assertThat(actual).containsExactly(1L, 2L, 3L, 60L);
  }
}
