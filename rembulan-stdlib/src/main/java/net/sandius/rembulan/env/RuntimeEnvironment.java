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

import net.sandius.rembulan.LuaRuntimeException;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileSystem;
import java.time.Clock;

/**
 * The runtime environment used by functions in the standard library.
 *
 * <p>To obtain instances of this interface, use the utility class {@link RuntimeEnvironments}.</p>
 */
public interface RuntimeEnvironment {

	/**
	 * Returns the standard input stream.
	 *
	 * @return  the standard input stream
	 */
	@Nullable InputStream standardInput();

	/**
	 * Returns the standard output stream.
	 *
	 * @return  the standard output stream
	 */
	@Nullable OutputStream standardOutput();

	/**
	 * Returns the standard error stream.
	 *
	 * @return  the standard output stream
	 */
	@Nullable OutputStream standardError();

	/**
	 * Returns the file system.
	 *
	 * @return  the file system
	 */
	FileSystem fileSystem();

	/**
	 * Returns the value of the environment variable {@code name}, or {@code null} when
	 * {@code name} is not defined.
	 *
	 * @param name  the name of the environment variable, must not be {@code null}
	 * @return  the value of the environment variable {@code name} (possibly {@code null})
	 *
	 * @throws NullPointerException  if {@code name} is {@code null}
	 */
	@Nullable String getEnv(String name);

	/**
	 * Returns an approximation of the CPU time used by this program in seconds.
	 *
	 * @return  an approximation of the CPU time used by this program in seconds
	 *
	 * @throws UnsupportedOperationException  if this operation is not supported by the
	 *                                        runtime environment
	 */
	double getCpuTime();

	/**
	 * Returns the wall clock of {@code os.time} and {@code os.date}: its instant is the
	 * current time, its zone the local time zone.
	 *
	 * <p>The default implementation returns {@link Clock#systemDefaultZone()}: the system
	 * clock in the JVM's default time zone.</p>
	 *
	 * @return  the wall clock, not {@code null}
	 */
	default Clock wallClock() {
		return Clock.systemDefaultZone();
	}

	/**
	 * Returns the factory for the temporary files of {@code io.tmpfile}, or {@code null} if
	 * this runtime environment provides no temporary files.
	 *
	 * <p>The default implementation returns {@code null}.</p>
	 *
	 * @return  the temporary file factory (possibly {@code null})
	 */
	default @Nullable TempFileFactory tempFileFactory() {
		return null;
	}

	/**
	 * Creates a new, empty file with a unique name for temporary use and returns its name, for
	 * {@code os.tmpname}. The file is not removed automatically: that is up to the script.
	 *
	 * <p>An environment that does not provide such files throws an exception: a
	 * {@link LuaRuntimeException} gives the script an error with its message. The default
	 * implementation does that.</p>
	 *
	 * @return  the name of the new file, not {@code null}
	 *
	 * @throws IOException  if no file could be created ({@code os.tmpname} raises the error
	 *                      "unable to generate a unique filename")
	 */
	default String tmpName() throws IOException {
		throw new LuaRuntimeException("os.tmpname is not supported by this runtime environment");
	}

	/**
	 * Runs {@code command} in the operating system's shell and waits for it to end, for
	 * {@code os.execute}, as the ISO C function {@code system} does. If {@code command} is
	 * {@code null}, runs nothing and returns a non-zero value if a shell is available, 0 if
	 * not.
	 *
	 * <p>An environment that does not allow running commands returns 0 for {@code null} and
	 * else throws an exception: a {@link LuaRuntimeException} gives the script an error with
	 * its message. The default implementation does that.</p>
	 *
	 * @param command  the command, may be {@code null}
	 * @return  the exit status of the command; for {@code command == null}, whether a shell is
	 *          available
	 *
	 * @throws IOException  if the shell could not be run ({@code os.execute} returns
	 *                      <b>nil</b>, the message and an error number)
	 */
	default int execute(@Nullable String command) throws IOException {
		if (command == null) {
			return 0;
		}
		throw new LuaRuntimeException("os.execute is not supported by this runtime environment");
	}

	/**
	 * Starts {@code command} in the operating system's shell without waiting for it, for
	 * {@code io.popen}, as the POSIX function {@code popen} does. If {@code write} is
	 * {@code false}, the caller reads the command's standard output from
	 * {@link Process#getInputStream()}; if it is {@code true}, the caller writes the command's
	 * standard input to {@link Process#getOutputStream()}. The command's other standard streams
	 * are the environment's.
	 *
	 * <p>{@link Process#waitFor()} returns the exit status as {@link #execute(String)} does,
	 * when the command has ended and its output reached the environment's streams.</p>
	 *
	 * <p>An environment that does not allow running commands throws an exception: a
	 * {@link LuaRuntimeException} gives the script an error with its message. The default
	 * implementation does that.</p>
	 *
	 * @param command  the command, must not be {@code null}
	 * @param write  {@code true} to write to the command, {@code false} to read from it
	 * @return  the started process
	 *
	 * @throws IOException  if the shell could not be started ({@code io.popen} returns
	 *                      <b>nil</b>, the message and an error number)
	 */
	default Process popen(String command, boolean write) throws IOException {
		throw new LuaRuntimeException("io.popen is not supported by this runtime environment");
	}

	/**
	 * Ends the host program with the exit status {@code status}, for {@code os.exit}. If
	 * {@code close} is {@code true}, the script asked to close the Lua state before.
	 *
	 * <p>An environment that does not allow ending the program throws an exception: a
	 * {@link LuaRuntimeException} gives the script an error with its message. The default
	 * implementation does that. If this method returns, {@code os.exit} returns no values.</p>
	 *
	 * @param status  the exit status
	 * @param close  whether to close the Lua state first
	 */
	default void exit(int status, boolean close) {
		throw new LuaRuntimeException("os.exit is not supported by this runtime environment");
	}

}
