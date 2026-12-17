/*
 * Copyright 2016 Miroslav Janíček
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

package net.sandius.rembulan.env;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.lang.management.ManagementFactory;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.Objects;

class SystemRuntimeEnvironment implements RuntimeEnvironment {

	private final @Nullable InputStream in;
	private final @Nullable OutputStream out;
	private final @Nullable OutputStream err;

	private static final SystemRuntimeEnvironment INSTANCE = new SystemRuntimeEnvironment(
			System.in, System.out, System.err);

	SystemRuntimeEnvironment(@Nullable InputStream in, @Nullable OutputStream out, @Nullable OutputStream err) {
		this.in = in;
		this.out = out;
		this.err = err;
	}

	public static SystemRuntimeEnvironment getInstance() {
		return INSTANCE;
	}

	@Override
	public @Nullable InputStream standardInput() {
		return in;
	}

	@Override
	public @Nullable OutputStream standardOutput() {
		return out;
	}

	@Override
	public @Nullable OutputStream standardError() {
		return err;
	}

	@Override
	public FileSystem fileSystem() {
		return FileSystems.getDefault();
	}

	@Override
	public String getEnv(String name) {
		return System.getenv(name);
	}

	@Override
	public double getCpuTime() {
		// FIXME: this really isn't a good idea...
		long nanos = ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime();
		return nanos / 1000000000.0;
	}

	/**
	 * Creates the files in the system's temporary directory. They are removed when closed, or
	 * else when the JVM exits (on some systems only if it exits normally).
	 */
	@Override
	public TempFileFactory tempFileFactory() {
		return () -> {
			Path path = Files.createTempFile("lua", ".tmp");
			return Files.newByteChannel(path, StandardOpenOption.READ, StandardOpenOption.WRITE,
					StandardOpenOption.DELETE_ON_CLOSE);
		};
	}

	@Override
	public String tmpName() throws IOException {
		return Files.createTempFile("lua_", "").toString();
	}

	private static boolean isWindows() {
		return System.getProperty("os.name", "").startsWith("Windows");
	}

	/**
	 * Runs {@code command} with {@code /bin/sh -c} ({@code cmd.exe /c} on Windows). Its
	 * standard streams are this environment's: inherited where those are the JVM's own,
	 * else its output is copied to them and its input is empty.
	 *
	 * <p>The JVM reports a command ended by a signal as the exit status 128 + the signal.</p>
	 */
	@Override
	public int execute(@Nullable String command) throws IOException {
		if (command == null) {
			return isWindows() || Files.isExecutable(Paths.get("/bin/sh")) ? 1 : 0;
		}

		ProcessBuilder builder = shell(command);
		builder.redirectInput(in == System.in ? ProcessBuilder.Redirect.INHERIT : ProcessBuilder.Redirect.PIPE);
		builder.redirectOutput(out == System.out ? ProcessBuilder.Redirect.INHERIT : ProcessBuilder.Redirect.PIPE);
		builder.redirectError(err == System.err ? ProcessBuilder.Redirect.INHERIT : ProcessBuilder.Redirect.PIPE);

		flush(out);
		flush(err);
		Process process = builder.start();
		if (in != System.in) {
			process.getOutputStream().close();
		}
		Thread outCopy = out != System.out ? copy(process.getInputStream(), out) : null;
		Thread errCopy = err != System.err ? copy(process.getErrorStream(), err) : null;
		try {
			int status = process.waitFor();
			if (outCopy != null) outCopy.join();
			if (errCopy != null) errCopy.join();
			return status;
		}
		catch (InterruptedException ex) {
			process.destroy();
			Thread.currentThread().interrupt();
			throw new InterruptedIOException("interrupted while waiting for the command");
		}
	}

	/**
	 * Starts {@code command} with {@code /bin/sh -c} ({@code cmd.exe /c} on Windows). The
	 * caller reads its output or writes its input; its other standard streams are this
	 * environment's: inherited where those are the JVM's own, else its output is copied to them
	 * and its input is empty.
	 *
	 * <p>The JVM reports a command ended by a signal as the exit status 128 + the signal.</p>
	 */
	@Override
	public Process popen(String command, boolean write) throws IOException {
		Objects.requireNonNull(command);
		ProcessBuilder builder = shell(command);
		builder.redirectInput(write || in != System.in ? ProcessBuilder.Redirect.PIPE : ProcessBuilder.Redirect.INHERIT);
		builder.redirectOutput(!write || out != System.out ? ProcessBuilder.Redirect.PIPE : ProcessBuilder.Redirect.INHERIT);
		builder.redirectError(err == System.err ? ProcessBuilder.Redirect.INHERIT : ProcessBuilder.Redirect.PIPE);

		flush(out);
		flush(err);
		Process process = builder.start();
		if (!write && in != System.in) {
			process.getOutputStream().close();
		}
		Thread outCopy = write && out != System.out ? copy(process.getInputStream(), out) : null;
		Thread errCopy = err != System.err ? copy(process.getErrorStream(), err) : null;
		return outCopy == null && errCopy == null
				? process
				: new CopyingProcess(process, outCopy, errCopy);
	}

	private static ProcessBuilder shell(String command) {
		return isWindows()
				? new ProcessBuilder("cmd.exe", "/c", command)
				: new ProcessBuilder("/bin/sh", "-c", command);
	}

	/**
	 * A process whose output threads copy to the environment's streams: {@link #waitFor()}
	 * returns when they are done too.
	 */
	private static final class CopyingProcess extends Process {

		private final Process process;
		private final @Nullable Thread outCopy;
		private final @Nullable Thread errCopy;

		CopyingProcess(Process process, @Nullable Thread outCopy, @Nullable Thread errCopy) {
			this.process = process;
			this.outCopy = outCopy;
			this.errCopy = errCopy;
		}

		@Override
		public OutputStream getOutputStream() {
			return process.getOutputStream();
		}

		@Override
		public InputStream getInputStream() {
			return process.getInputStream();
		}

		@Override
		public InputStream getErrorStream() {
			return process.getErrorStream();
		}

		@Override
		public int waitFor() throws InterruptedException {
			int status = process.waitFor();
			if (outCopy != null) outCopy.join();
			if (errCopy != null) errCopy.join();
			return status;
		}

		@Override
		public int exitValue() {
			return process.exitValue();
		}

		@Override
		public boolean isAlive() {
			return process.isAlive();
		}

		@Override
		public void destroy() {
			process.destroy();
		}

		@Override
		public Process destroyForcibly() {
			process.destroyForcibly();
			return this;
		}

	}

	/** Copies {@code from} to {@code to} (if not {@code null}) on a thread of its own. */
	private static Thread copy(InputStream from, @Nullable OutputStream to) {
		Thread thread = new Thread(() -> {
			byte[] buffer = new byte[8192];
			try {
				int n;
				while ((n = from.read(buffer)) >= 0) {
					if (to != null) {
						to.write(buffer, 0, n);
					}
				}
				flush(to);
			}
			catch (IOException ex) {
				// the command's output is lost: as with a closed stream
			}
		}, "process output");
		thread.setDaemon(true);
		thread.start();
		return thread;
	}

	private static void flush(@Nullable OutputStream stream) {
		if (stream != null) {
			try {
				stream.flush();
			}
			catch (IOException ex) {
				// nothing to do: as C's exit, which ignores errors of the final flush
			}
		}
	}

	/** Flushes this environment's output streams and ends the JVM with {@code status}. */
	@Override
	public void exit(int status, boolean close) {
		flush(out);
		flush(err);
		System.exit(status);
	}

}
