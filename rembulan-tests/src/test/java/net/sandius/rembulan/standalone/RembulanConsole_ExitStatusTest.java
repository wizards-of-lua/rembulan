package net.sandius.rembulan.standalone;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.Test;

/**
 * The standalone console exits with 0 if the script ran without an error, else with 1, as
 * Lua 5.3's {@code lua} (#74).
 */
public class RembulanConsole_ExitStatusTest {

  @Test
  public void test_a_script_without_an_error__0() throws Exception {
    assertThat(ConsoleProcess.runScript("local x = 1").status).isEqualTo(0);
  }

  @Test
  public void test_an_error__1() throws Exception {
    ConsoleProcess actual = ConsoleProcess.runScript("error('boom')");
    assertThat(actual.status).isEqualTo(1);
    assertThat(actual.err).contains("boom");
  }

  @Test
  public void test_a_syntax_error__1() throws Exception {
    assertThat(ConsoleProcess.runScript("local x = =").status).isEqualTo(1);
  }

  @Test
  public void test_a_missing_file__1() throws Exception {
    Path dir = Files.createTempDirectory("rembulan-console");
    try {
      assertThat(ConsoleProcess.run(dir.resolve("missing.lua").toString()).status).isEqualTo(1);
    } finally {
      Files.delete(dir);
    }
  }

  @Test
  public void test_an_error_in_an_option__1_and_the_steps_after_it_do_not_run() throws Exception {
    ConsoleProcess actual = ConsoleProcess.run("-e", "x = 1", "-e", "error('boom')", "-e",
        "io.write('after')");
    assertThat(actual.status).isEqualTo(1);
    assertThat(actual.out).isEmpty();
  }

}
