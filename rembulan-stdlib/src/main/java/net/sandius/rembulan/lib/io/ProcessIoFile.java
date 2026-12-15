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

package net.sandius.rembulan.lib.io;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.util.Objects;
import net.sandius.rembulan.ByteString;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.lib.IoFile;
import net.sandius.rembulan.runtime.ReturnBuffer;
import net.sandius.rembulan.runtime.WorkMeter;

/**
 * An IoFile of {@code io.popen}: reads the standard output of a process, or writes its standard
 * input.
 *
 * <p>
 * Like a pipe in Lua, it cannot seek ("Illegal seek"), and reading a file for writing or writing a
 * file for reading fails with "Bad file descriptor". {@link #close()} waits for the process to end
 * and keeps its {@linkplain #exitStatus() exit status}; {@link #release()} kills it instead.
 * </p>
 */
public class ProcessIoFile extends IoFile {

  private static final ByteString EXIT = ByteString.constOf("exit");

  private final Process process;
  private final InputStreamChannel channel;
  private final ChannelReader reader;
  private final OutputStream out;
  private boolean closed;
  private int exitStatus;

  /** A file that reads the standard output of {@code process}. */
  public static ProcessIoFile reading(Process process, Table metatable, Object userValue) {
    return new ProcessIoFile(process, false, metatable, userValue);
  }

  /** A file that writes the standard input of {@code process}. */
  public static ProcessIoFile writing(Process process, Table metatable, Object userValue) {
    return new ProcessIoFile(process, true, metatable, userValue);
  }

  private ProcessIoFile(Process process, boolean write, Table metatable, Object userValue) {
    super(metatable, userValue);
    this.process = Objects.requireNonNull(process);
    if (write) {
      this.channel = null;
      this.reader = null;
      this.out = new BufferedOutputStream(process.getOutputStream());
    } else {
      this.channel = new InputStreamChannel(process.getInputStream());
      this.reader = new ChannelReader(channel);
      this.out = null;
    }
  }

  private void checkReadable() throws IOException {
    checkClosed();
    if (reader == null) {
      throw new UnsupportedOperationException("Bad file descriptor");
    }
  }

  private void checkWritable() throws IOException {
    checkClosed();
    if (out == null) {
      throw new UnsupportedOperationException("Bad file descriptor");
    }
  }

  /**
   * Returns the exit status of the process, as {@code os.execute} reports it; valid after
   * {@link #close()}.
   */
  public int exitStatus() {
    return exitStatus;
  }

  @Override
  public boolean isClosed() {
    return closed;
  }

  /**
   * As Lua 5.3 ({@code luaL_execresult}): what {@code os.execute} returns for the exit status,
   * {@code true} only for 0, then {@code "exit"} and the status.
   */
  @Override
  protected void setCloseResult(ReturnBuffer buffer) {
    buffer.setTo(exitStatus == 0 ? Boolean.TRUE : null, EXIT, (long) exitStatus);
  }

  /** Closes the stream to or from the process and waits for the process to end. */
  @Override
  public void close() throws IOException {
    if (closed) {
      return;
    }
    closed = true;
    try {
      closeStream();
    } finally {
      try {
        exitStatus = process.waitFor();
      } catch (InterruptedException ex) {
        process.destroy();
        Thread.currentThread().interrupt();
        throw new InterruptedIOException("interrupted while waiting for the command");
      }
    }
  }

  /** Kills the process if it is still running, without waiting for it, and closes the stream. */
  @Override
  public void release() throws IOException {
    if (closed) {
      return;
    }
    closed = true;
    process.destroyForcibly();
    closeStream();
  }

  private void closeStream() throws IOException {
    if (out != null) {
      try {
        out.close();
      } catch (IOException ex) {
        // the process has ended or closed its input: as a broken pipe, nothing more to write
      }
    } else {
      channel.close();
    }
  }

  @Override
  public void flush() throws IOException {
    checkClosed();
    if (out != null) {
      out.flush();
    }
  }

  @Override
  public void write(ByteString s) throws IOException {
    checkWritable();
    s.writeTo(out);
    flushAfterWrite(s);
  }

  @Override
  public long seek(Whence whence, long offset) throws IOException {
    checkClosed();
    throw new IOException("Illegal seek");
  }

  @Override
  public ByteString readLine(boolean returnEol) throws IOException {
    checkReadable();
    return reader.readLine(returnEol);
  }

  @Override
  public Number readNumber() throws IOException {
    checkReadable();
    return reader.readNumber();
  }

  @Override
  public ByteString readRestOfFile() throws IOException {
    checkReadable();
    return reader.readRestOfFile();
  }

  @Override
  public ByteString readChunk(long len) throws IOException {
    checkReadable();
    return reader.readChunk(len);
  }

  @Override
  protected void setReadMeter(WorkMeter meter) {
    if (reader != null) {
      reader.setMeter(meter);
    }
  }

}
