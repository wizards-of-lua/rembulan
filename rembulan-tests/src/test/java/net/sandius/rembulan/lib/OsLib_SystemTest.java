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
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.Assume;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

import net.sandius.rembulan.LuaRuntimeException;
import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.Variable;
import net.sandius.rembulan.compiler.CompilerChunkLoader;
import net.sandius.rembulan.env.RuntimeEnvironment;
import net.sandius.rembulan.env.RuntimeEnvironments;
import net.sandius.rembulan.env.TempFileFactory;
import net.sandius.rembulan.exec.DirectCallExecutor;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.testenv.RefusingFileSystem;
import net.sandius.rembulan.testenv.TestBase;

/**
 * {@code os.remove}, {@code os.rename}, {@code os.tmpname}, {@code os.setlocale},
 * {@code os.execute} and {@code os.exit}: the results of PUC-Lua 5.3.6 on Linux. {@code exit},
 * {@code execute} and {@code tmpname} go through the runtime environment; {@code os.exit} is only
 * tested with a {@link RecordingEnvironment}, since the system's would end the test JVM. Without a
 * runtime environment, the functions that need one raise an error (as io's do without a file system).
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class OsLib_SystemTest extends TestBase {

  private static boolean isWindows() {
    return System.getProperty("os.name", "").startsWith("Windows");
  }

  private static Object[] runIn(RuntimeEnvironment runtimeEnvironment, String program, Object... args)
      throws Exception {
    StateContext state = StateContexts.newDefaultInstance();
    Table env = StandardLibrary.in(runtimeEnvironment).installInto(state);
    LuaFunction main = CompilerChunkLoader.of("OsLib_SystemTest")
        .loadTextChunk(new Variable(env), "test", program);
    return DirectCallExecutor.newExecutor().call(state, main, args);
  }

  /** The standard library with the system environment, but {@code os} with {@code osEnvironment}. */
  private static Object[] runWithOs(RuntimeEnvironment osEnvironment, String program)
      throws Exception {
    StateContext state = StateContexts.newDefaultInstance();
    Table env = StandardLibrary.in(RuntimeEnvironments.system()).installInto(state);
    OsLib.installInto(state, env, osEnvironment);
    LuaFunction main = CompilerChunkLoader.of("OsLib_SystemTest")
        .loadTextChunk(new Variable(env), "test", program);
    return DirectCallExecutor.newExecutor().call(state, main);
  }

  // without a runtime environment or a file system

  @Test
  public void test_without_a_runtime_environment() throws Exception {
    for (String call : new String[] {"os.clock", "os.date", "os.execute, 'true'", "os.exit",
        "os.getenv, 'HOME'", "os.remove, 'x'", "os.rename, 'a', 'b'", "os.time", "os.tmpname"}) {
      assertThat(runWithOs(null, "return pcall(" + call + ")")).as(call)
          .containsExactly(false, "no runtime environment");
    }
  }

  @Test
  public void test_a_host_can_install_the_functions_one_by_one() throws Exception {
    StateContext state = StateContexts.newDefaultInstance();
    Table env = state.newTable();
    env.rawset("pcall", BasicLib.pcall());
    env.rawset("getenv", OsLib.getenv(RuntimeEnvironments.system()));
    env.rawset("clock", OsLib.clock(null));
    LuaFunction main = CompilerChunkLoader.of("OsLib_SystemTest")
        .loadTextChunk(new Variable(env), "test", "return getenv('PATH') ~= nil, pcall(clock)");
    assertThat(DirectCallExecutor.newExecutor().call(state, main))
        .containsExactly(true, false, "no runtime environment");
  }

  @Test
  public void test_difftime_and_setlocale_need_no_runtime_environment() throws Exception {
    assertThat(runWithOs(null, "return os.difftime(5, 2), os.setlocale()")).containsExactly(3.0, "C");
  }

  @Test
  public void test_remove_and_rename_without_a_file_system() throws Exception {
    RecordingEnvironment env = new RecordingEnvironment();
    env.noFileSystem = true;
    assertThat(runWithOs(env, "return pcall(os.remove, 'x')")).containsExactly(false, "no filesystem");
    assertThat(runWithOs(env, "return pcall(os.rename, 'a', 'b')")).containsExactly(false, "no filesystem");
  }

  @Test
  public void test_remove_and_rename_report_a_name_the_file_system_refuses() throws Exception {
    RecordingEnvironment env = new RecordingEnvironment();
    env.refusingFileSystem = true;
    assertThat(runWithOs(env, "return os.remove('x')")).containsExactly(null, "x: refused", 5L);
    assertThat(runWithOs(env, "return os.rename('a', 'b')")).containsExactly(null, "refused", 5L);
  }

  // os.remove

  @Test
  public void test_remove_a_file() throws Exception {
    Path file = createTempFile("x");
    assertThat(run("return os.remove(...)", file.toString())).containsExactly(true);
    assertThat(Files.exists(file)).isFalse();
  }

  @Test
  public void test_remove_an_empty_directory() throws Exception {
    Path dir = Files.createTempDirectory("os-remove");
    assertThat(run("return os.remove(...)", dir.toString())).containsExactly(true);
    assertThat(Files.exists(dir)).isFalse();
  }

  @Test
  public void test_remove_a_missing_file() throws Exception {
    String name = createTempFile("x").getParent().resolve("missing").toString();
    assertThat(run("return os.remove(...)", name))
        .containsExactly(null, name + ": No such file or directory", 2L);
  }

  @Test
  public void test_remove_a_directory_that_is_not_empty() throws Exception {
    Path file = createTempFile("x");
    String dir = file.getParent().toString();
    assertThat(run("return os.remove(...)", dir))
        .containsExactly(null, dir + ": Directory not empty", 39L);
  }

  @Test
  public void test_remove_without_a_name() throws Exception {
    assertThat(run("return pcall(os.remove)"))
        .containsExactly(false, "bad argument #1 to 'remove' (string expected, got no value)");
  }

  // os.rename

  @Test
  public void test_rename_replaces_an_existing_file() throws Exception {
    Path from = createTempFile("from");
    Path to = createTempFile("to");
    assertThat(run("return os.rename(...)", from.toString(), to.toString())).containsExactly(true);
    assertThat(Files.exists(from)).isFalse();
    assertThat(new String(Files.readAllBytes(to), StandardCharsets.UTF_8)).isEqualTo("from");
  }

  @Test
  public void test_rename_a_missing_file_has_no_file_name_in_the_message() throws Exception {
    Path dir = createTempFile("x").getParent();
    assertThat(run("return os.rename(...)", dir.resolve("missing").toString(), dir.resolve("y").toString()))
        .containsExactly(null, "No such file or directory", 2L);
  }

  @Test
  public void test_rename_without_a_new_name() throws Exception {
    assertThat(run("return pcall(os.rename, 'a')"))
        .containsExactly(false, "bad argument #2 to 'rename' (string expected, got no value)");
  }

  // os.tmpname

  @Test
  public void test_tmpname_creates_an_empty_file() throws Exception {
    Object[] result = run("return os.tmpname()");
    assertThat(result).hasSize(1);
    Path file = createTempFile("x").getFileSystem().getPath((String) result[0]);
    try {
      assertThat(Files.isRegularFile(file)).isTrue();
      assertThat(Files.size(file)).isEqualTo(0L);
    }
    finally {
      Files.deleteIfExists(file);
    }
  }

  @Test
  public void test_tmpname_raises_an_error_when_no_file_can_be_made() throws Exception {
    RecordingEnvironment env = new RecordingEnvironment();
    env.tmpNameFailure = new IOException("disk full");
    assertThat(runIn(env, "return pcall(os.tmpname)"))
        .containsExactly(false, "unable to generate a unique filename");
  }

  // os.setlocale

  @Test
  public void test_setlocale_knows_only_the_c_locale() throws Exception {
    assertThat(run("return os.setlocale(), os.setlocale('C'), os.setlocale(''), os.setlocale('POSIX'),"
        + " os.setlocale('de_DE'), os.setlocale(nil, 'time'), os.setlocale('C', 'numeric'), os.setlocale(1)"))
        .containsExactly("C", "C", "C", "C", null, "C", "C", null);
  }

  @Test
  public void test_setlocale_with_an_invalid_category() throws Exception {
    assertThat(run("return pcall(os.setlocale, 'C', 'x')"))
        .containsExactly(false, "bad argument #2 to 'setlocale' (invalid option 'x')");
  }

  // os.execute

  @Test
  public void test_execute_in_the_system_shell() throws Exception {
    Assume.assumeFalse(isWindows());
    assertThat(run("return os.execute()")).containsExactly(true);
    assertThat(run("return os.execute('true')")).containsExactly(true, "exit", 0L);
    assertThat(run("return os.execute('exit 3')")).containsExactly(null, "exit", 3L);
  }

  @Test
  public void test_execute_writes_to_the_environment_s_output() throws Exception {
    Assume.assumeFalse(isWindows());
    ByteArrayOutputStream output = captureOutput();
    assertThat(run("return os.execute('echo hi; echo err >&2')")).containsExactly(true, "exit", 0L);
    assertThat(getString(output)).isEqualTo("hi\n");
  }

  @Test
  public void test_execute_results_from_the_environment() throws Exception {
    RecordingEnvironment env = new RecordingEnvironment();
    env.status = 0;
    assertThat(runIn(env, "return os.execute()")).containsExactly(false);
    env.status = 1;
    assertThat(runIn(env, "return os.execute()")).containsExactly(true);
    env.status = 0;
    assertThat(runIn(env, "return os.execute('a')")).containsExactly(true, "exit", 0L);
    env.status = 7;
    assertThat(runIn(env, "return os.execute('b')")).containsExactly(null, "exit", 7L);
    assertThat(env.commands).containsExactly(null, null, "a", "b");
    env.executeFailure = new NoSuchFileException("/bin/sh");
    assertThat(runIn(env, "return os.execute('c')")).containsExactly(null, "No such file or directory", 2L);
  }

  @Test
  public void test_execute_with_a_bad_command() throws Exception {
    assertThat(run("return pcall(os.execute, {})"))
        .containsExactly(false, "bad argument #1 to 'execute' (string expected, got table)");
  }

  // os.exit

  @Test
  public void test_exit_status_and_close() throws Exception {
    RecordingEnvironment env = new RecordingEnvironment();
    runIn(env, "os.exit() os.exit(true) os.exit(false) os.exit(7) os.exit('3') os.exit(true, true) os.exit(0, false)");
    assertThat(env.exits).containsExactly("0", "0", "1", "7", "3", "0 close", "0");
  }

  @Test
  public void test_exit_returns_nothing_when_the_environment_returns() throws Exception {
    assertThat(runIn(new RecordingEnvironment(), "return select('#', os.exit()), 'after'"))
        .containsExactly(0L, "after");
  }

  @Test
  public void test_exit_raises_the_environment_s_error() throws Exception {
    RecordingEnvironment env = new RecordingEnvironment();
    env.exitError = new LuaRuntimeException("not supported");
    assertThat(runIn(env, "return pcall(os.exit, 1)")).containsExactly(false, "not supported");
  }

  @Test
  public void test_exit_with_a_bad_status() throws Exception {
    RecordingEnvironment env = new RecordingEnvironment();
    assertThat(runIn(env, "return pcall(os.exit, 1.5)"))
        .containsExactly(false, "bad argument #1 to 'exit' (number has no integer representation)");
    assertThat(runIn(env, "return pcall(os.exit, {})"))
        .containsExactly(false, "bad argument #1 to 'exit' (number expected, got table)");
    assertThat(env.exits).isEmpty();
  }

  // an environment that implements only what older versions of Rembulan asked for

  @Test
  public void test_an_environment_without_the_newer_methods_refuses_them() throws Exception {
    RuntimeEnvironment env = new MinimalEnvironment();
    assertThat(runIn(env, "return os.execute()")).containsExactly(false);
    for (String call : new String[] {"os.execute, 'true'", "io.popen, 'true'", "os.exit, 1", "os.tmpname"}) {
      String function = call.split(",")[0];
      assertThat(runIn(env, "return pcall(" + call + ")")).as(call)
          .containsExactly(false, function + " is not supported by this runtime environment");
    }
    assertThat(runIn(env, "return pcall(io.tmpfile)"))
        .containsExactly(false, "temporary files are not available");
  }

  /** The system environment, without the methods that have a default. */
  private static class MinimalEnvironment implements RuntimeEnvironment {

    private final RuntimeEnvironment system = RuntimeEnvironments.system();

    @Override
    public InputStream standardInput() {
      return system.standardInput();
    }

    @Override
    public OutputStream standardOutput() {
      return system.standardOutput();
    }

    @Override
    public OutputStream standardError() {
      return system.standardError();
    }

    @Override
    public FileSystem fileSystem() {
      return system.fileSystem();
    }

    @Override
    public String getEnv(String name) {
      return system.getEnv(name);
    }

    @Override
    public double getCpuTime() {
      return system.getCpuTime();
    }

  }

  /** The system environment, but {@code exit}, {@code execute} and {@code tmpName} are recorded. */
  private static class RecordingEnvironment implements RuntimeEnvironment {

    private final RuntimeEnvironment system = RuntimeEnvironments.system();
    final List<String> exits = new ArrayList<>();
    final List<String> commands = new ArrayList<>();
    RuntimeException exitError;
    int status;
    IOException executeFailure;
    IOException tmpNameFailure;
    boolean noFileSystem;
    boolean refusingFileSystem;

    @Override
    public InputStream standardInput() {
      return system.standardInput();
    }

    @Override
    public OutputStream standardOutput() {
      return system.standardOutput();
    }

    @Override
    public OutputStream standardError() {
      return system.standardError();
    }

    @Override
    public FileSystem fileSystem() {
      if (noFileSystem) {
        return null;
      }
      return refusingFileSystem
          ? new RefusingFileSystem(system.fileSystem(), new IllegalArgumentException("refused"))
          : system.fileSystem();
    }

    @Override
    public String getEnv(String name) {
      return system.getEnv(name);
    }

    @Override
    public double getCpuTime() {
      return system.getCpuTime();
    }

    @Override
    public TempFileFactory tempFileFactory() {
      return system.tempFileFactory();
    }

    @Override
    public void exit(int status, boolean close) {
      if (exitError != null) {
        throw exitError;
      }
      exits.add(status + (close ? " close" : ""));
    }

    @Override
    public int execute(String command) throws IOException {
      if (executeFailure != null) {
        throw executeFailure;
      }
      commands.add(command);
      return status;
    }

    @Override
    public Process popen(String command, boolean write) throws IOException {
      return system.popen(command, write);
    }

    @Override
    public String tmpName() throws IOException {
      if (tmpNameFailure != null) {
        throw tmpNameFailure;
      }
      return system.tmpName();
    }

  }

  /** A file system whose {@code getPath} refuses every name, as a restricted one may. */
}
