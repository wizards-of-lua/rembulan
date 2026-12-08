package net.sandius.rembulan.standalone;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.TimeUnit;

import org.junit.Test;

/**
 * The standalone console writes all that a script wrote to standard output and standard error,
 * also after the last newline, as C's {@code exit} flushes them (#73). The console runs in its
 * own process: it ends with {@code System.exit}.
 */
public class RembulanConsole_OutputTest {

  /** The exit status, standard output and standard error of the console running a script. */
  private static String[] runConsole(String script) throws Exception {
    Path file = Files.createTempFile("rembulan-output", ".lua");
    try {
      Files.write(file, script.getBytes(StandardCharsets.UTF_8));
      String java = Paths.get(System.getProperty("java.home"), "bin", "java").toString();
      Process process = new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"),
          RembulanConsole.class.getName(), file.toString())
          .redirectInput(new File(isWindows() ? "NUL" : "/dev/null"))
          .start();
      ByteArrayOutputStream err = new ByteArrayOutputStream();
      Thread errReader = new Thread(() -> copy(process.getErrorStream(), err));
      errReader.start();
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      copy(process.getInputStream(), out);
      errReader.join();
      assertThat(process.waitFor(60, TimeUnit.SECONDS)).isTrue();
      return new String[] {String.valueOf(process.exitValue()),
          new String(out.toByteArray(), StandardCharsets.UTF_8),
          new String(err.toByteArray(), StandardCharsets.UTF_8)};
    } finally {
      Files.delete(file);
    }
  }

  private static void copy(InputStream from, ByteArrayOutputStream to) {
    byte[] buffer = new byte[8192];
    try {
      int n;
      while ((n = from.read(buffer)) != -1) {
        to.write(buffer, 0, n);
      }
    } catch (IOException ex) {
      throw new RuntimeException(ex);
    }
  }

  private static boolean isWindows() {
    return System.getProperty("os.name").startsWith("Windows");
  }

  @Test
  public void test_output_after_the_last_newline_is_written() throws Exception {
    String[] actual = runConsole("io.write('x\\n', string.rep('a', 2000)) io.stderr:write('err')");
    assertThat(actual[1]).isEqualTo("x\n" + repeat('a', 2000));
    assertThat(actual[2]).isEqualTo("err");
  }

  @Test
  public void test_output_before_os_exit_is_written() throws Exception {
    String[] actual = runConsole("io.write('out') io.stderr:write('err') os.exit(3)");
    assertThat(actual).containsExactly("3", "out", "err");
  }

  private static String repeat(char c, int n) {
    StringBuilder bld = new StringBuilder(n);
    for (int i = 0; i < n; i++) {
      bld.append(c);
    }
    return bld.toString();
  }

}
