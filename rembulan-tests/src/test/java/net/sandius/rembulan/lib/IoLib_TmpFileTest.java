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

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;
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

@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class IoLib_TmpFileTest extends TestBase {

  private StateContext state;
  private Table env;
  private IoLib ioLib;
  private int chunkCount;

  private void install(RuntimeEnvironment runtimeEnvironment) {
    state = StateContexts.newDefaultInstance();
    env = StandardLibrary.in(runtimeEnvironment).installInto(state);
    ioLib = IoLib.installInto(state, env, runtimeEnvironment);
  }

  private Object[] exec(String program, Object... args) throws Exception {
    LuaFunction main = CompilerChunkLoader.of("TmpFileTest" + chunkCount++)
        .loadTextChunk(new Variable(env), "TmpFileTest", program);
    return DirectCallExecutor.newExecutor().call(state, main, args);
  }

  /** The system environment, but with its temporary files in {@code dir}. */
  private static RuntimeEnvironment tempFilesIn(Path dir) {
    return tempFilesIn(dir, new ArrayList<>(), new ArrayList<>());
  }

  /**
   * The system environment, but with its temporary files in {@code dir}; the path and channel of
   * each temporary file are added to {@code paths} and {@code channels}.
   */
  private static RuntimeEnvironment tempFilesIn(Path dir, List<Path> paths,
      List<SeekableByteChannel> channels) {
    RuntimeEnvironment system = RuntimeEnvironments.system();
    return new DelegatingEnvironment(system) {
      @Override
      public TempFileFactory tempFileFactory() {
        return () -> {
          Path path = Files.createTempFile(dir, "lua", ".tmp");
          SeekableByteChannel channel = Files.newByteChannel(path, StandardOpenOption.READ,
              StandardOpenOption.WRITE, StandardOpenOption.DELETE_ON_CLOSE);
          paths.add(path);
          channels.add(channel);
          return channel;
        };
      }
    };
  }

  private static long countFiles(Path dir) throws IOException {
    try (Stream<Path> files = Files.list(dir)) {
      return files.count();
    }
  }

  @Test
  public void test_io_tmpfile__is_a_file_opened_for_reading_and_writing() throws Exception {
    // Given:
    install(RuntimeEnvironments.system());
    String program = "" //
        + "local file = io.tmpfile()\n" //
        + "file:write('hello', ' ', 'world')\n" //
        + "file:seek('set', 6)\n" //
        + "local content = file:read('a')\n" //
        + "local open = io.type(file)\n" //
        + "file:close()\n" //
        + "return open, content, io.type(file)\n";

    // When:
    Object[] actual = exec(program);

    // Then:
    assertThat(actual).isEqualTo(new Object[] {"file", "world", "closed file"});
  }

  @Test
  public void test_io_tmpfile__is_removed_when_closed() throws Exception {
    // Given:
    Path dir = createTempFilename();
    Files.createDirectories(dir);
    List<Path> paths = new ArrayList<>();
    List<SeekableByteChannel> channels = new ArrayList<>();
    install(tempFilesIn(dir, paths, channels));

    // When:
    exec("tmp = io.tmpfile(); tmp:write('hello')");
    boolean openBeforeClose = channels.get(0).isOpen();
    exec("tmp:close()");

    // Then: the file's channel was closed, and the file is gone. Whether the file can be seen in
    // the directory while it is open depends on the platform: on Windows it stays until it is
    // closed, on Linux and macOS the JDK unlinks it right after opening it (DELETE_ON_CLOSE).
    assertThat(paths).hasSize(1);
    assertThat(openBeforeClose).isTrue();
    assertThat(channels.get(0).isOpen()).isFalse();
    assertThat(Files.exists(paths.get(0))).isFalse();
    assertThat(countFiles(dir)).isEqualTo(0);
  }

  @Test
  public void test_io_tmpfile__not_available_without_a_factory() throws Exception {
    // Given: an environment whose tempFileFactory is null
    install(new DelegatingEnvironment(RuntimeEnvironments.system()));
    String program = "" //
        + "local ok, msg = pcall(io.tmpfile)\n" //
        + "return ok, msg\n";

    // When:
    Object[] actual = exec(program);

    // Then:
    assertThat(actual[0]).isEqualTo(false);
    assertThat(String.valueOf(actual[1])).contains("temporary files are not available");
  }

  @Test
  public void test_io_file_functions__raise_without_a_file_system() throws Exception {
    // Given: an environment whose fileSystem is null
    install(new DelegatingEnvironment(RuntimeEnvironments.system()) {
      @Override
      public FileSystem fileSystem() {
        return null;
      }
    });
    String program = "" //
        + "local function msg(f, ...) return select(2, pcall(f, ...)) end\n" //
        + "return msg(io.open, 'x'), msg(io.input, 'x'), msg(io.output, 'x'),\n" //
        + "  msg(io.lines, 'x')\n";

    // When:
    Object[] actual = exec(program);

    // Then: as os.remove and os.rename, not a failure of the file
    assertThat(actual).containsExactly("no filesystem", "no filesystem", "no filesystem",
        "no filesystem");
  }

  @Test
  public void test_a_file_the_file_system_refuses_is_a_failure_not_an_error() throws Exception {
    // Given: a file system that refuses every path, also with an UnsupportedOperationException
    install(new DelegatingEnvironment(RuntimeEnvironments.system()) {
      @Override
      public FileSystem fileSystem() {
        return new RefusingFileSystem(FileSystems.getDefault(),
            new UnsupportedOperationException("refused"));
      }
    });
    String program = "" //
        + "local function msg(f, ...) return select(2, pcall(f, ...)) end\n" //
        + "local f, m = io.open('x')\n" //
        + "return f, m, msg(io.input, 'x'), msg(io.output, 'x'), msg(io.lines, 'x')\n";

    // When:
    Object[] actual = exec(program);

    // Then: io.open fails as for a file that is not there, the others raise "cannot open"
    assertThat(actual[0]).isNull();
    assertThat(actual[1]).isEqualTo("x: refused");
    assertThat(String.valueOf(actual[2])).contains("x").contains("refused");
    assertThat(String.valueOf(actual[3])).contains("x").contains("refused");
    assertThat(String.valueOf(actual[4])).contains("x").contains("refused");
  }

  @Test
  public void test_StandardLibrary_install__close_closes_the_open_files() throws Exception {
    // Given: the standard library installed by StandardLibrary alone
    Path dir = createTempFilename();
    Files.createDirectories(dir);
    Path path = createTempFile("one\n");
    state = StateContexts.newDefaultInstance();
    StandardLibrary.Installation installation =
        StandardLibrary.in(tempFilesIn(dir)).install(state);
    env = installation.globals();
    exec("" //
        + "tmp = io.tmpfile()\n" //
        + "opened = io.open(..., 'r')\n", path.toString());

    // When:
    installation.close();

    // Then:
    assertThat(exec("return io.type(tmp), io.type(opened), io.type(io.stdout)"))
        .containsExactly("closed file", "closed file", "file");
    assertThat(countFiles(dir)).isEqualTo(0);
  }

  @Test
  public void test_closeAll__closes_the_open_files_and_removes_temporary_files()
      throws Exception {
    // Given:
    Path dir = createTempFilename();
    Files.createDirectories(dir);
    install(tempFilesIn(dir));
    Path path = createTempFile("one\ntwo\n");
    exec("" //
        + "local path = ...\n" //
        + "tmp = io.tmpfile()\n" //
        + "opened = io.open(path, 'r')\n" //
        + "input = io.input(path)\n" //
        + "lines = io.lines(path)\n" //
        + "lines()\n" //
        + "closed = io.open(path, 'r')\n" //
        + "closed:close()\n", path.toString());

    // When:
    ioLib.closeAll();

    // Then:
    Object[] actual = exec("" //
        + "return io.type(tmp), io.type(opened), io.type(input), io.type(closed),\n" //
        + "  pcall(lines)\n");
    assertThat(actual).startsWith("closed file", "closed file", "closed file", "closed file",
        false);
    assertThat(countFiles(dir)).isEqualTo(0);
  }

  @Test
  public void test_closeAll__leaves_the_standard_files_open() throws Exception {
    // Given:
    captureOutput();
    install(RuntimeEnvironments.system(System.in, getOut(), System.err));

    // When:
    ioLib.closeAll();

    // Then:
    Object[] actual = exec("return io.type(io.stdout), io.type(io.output())");
    assertThat(actual).isEqualTo(new Object[] {"file", "file"});
  }

  /** Delegates everything but the temporary files to another environment: it has none. */
  private static class DelegatingEnvironment implements RuntimeEnvironment {

    private final RuntimeEnvironment delegate;

    DelegatingEnvironment(RuntimeEnvironment delegate) {
      this.delegate = delegate;
    }

    @Override
    public InputStream standardInput() {
      return delegate.standardInput();
    }

    @Override
    public OutputStream standardOutput() {
      return delegate.standardOutput();
    }

    @Override
    public OutputStream standardError() {
      return delegate.standardError();
    }

    @Override
    public FileSystem fileSystem() {
      return delegate.fileSystem();
    }

    @Override
    public String getEnv(String name) {
      return delegate.getEnv(name);
    }

    @Override
    public double getCpuTime() {
      return delegate.getCpuTime();
    }

    @Override
    public TempFileFactory tempFileFactory() {
      return null;
    }

    @Override
    public String tmpName() throws IOException {
      return delegate.tmpName();
    }

    @Override
    public int execute(String command) throws IOException {
      return delegate.execute(command);
    }

    @Override
    public Process popen(String command, boolean write) throws IOException {
      return delegate.popen(command, write);
    }

    @Override
    public void exit(int status, boolean close) {
      delegate.exit(status, close);
    }

  }

}
