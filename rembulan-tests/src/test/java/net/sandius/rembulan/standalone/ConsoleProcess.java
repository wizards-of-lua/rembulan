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

package net.sandius.rembulan.standalone;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The standalone console run in its own process, as it ends with {@code System.exit}: its exit
 * status, standard output and standard error. The console ends the lines of its messages as the
 * platform does; in {@link #err} they end with {@code \n} on every platform.
 */
final class ConsoleProcess {

	final int status;
	final String out;
	final String err;

	private ConsoleProcess(int status, String out, String err) {
		this.status = status;
		this.out = out;
		this.err = err;
	}

	/** Runs the console on a file that holds {@code script}. */
	static ConsoleProcess runScript(String script) throws Exception {
		Path file = Files.createTempFile("rembulan-console", ".lua");
		try {
			Files.write(file, script.getBytes(StandardCharsets.UTF_8));
			return run(file.toString());
		}
		finally {
			Files.delete(file);
		}
	}

	/** Runs the console with the command line arguments {@code args}, with an empty input. */
	static ConsoleProcess run(String... args) throws Exception {
		return runOn(new File(isWindows() ? "NUL" : "/dev/null"), args);
	}

	/** Runs the console with the command line arguments {@code args} on the input {@code input}. */
	static ConsoleProcess runWithInput(byte[] input, String... args) throws Exception {
		Path file = Files.createTempFile("rembulan-console", ".in");
		try {
			Files.write(file, input);
			return runOn(file.toFile(), args);
		}
		finally {
			Files.delete(file);
		}
	}

	private static ConsoleProcess runOn(File input, String... args) throws Exception {
		String java = Paths.get(System.getProperty("java.home"), "bin", "java").toString();
		List<String> command = new ArrayList<>(Arrays.asList(java, "-cp",
				System.getProperty("java.class.path"), RembulanConsole.class.getName()));
		command.addAll(Arrays.asList(args));
		Process process = new ProcessBuilder(command)
				.redirectInput(input)
				.start();
		ByteArrayOutputStream err = new ByteArrayOutputStream();
		Thread errReader = new Thread(() -> copy(process.getErrorStream(), err));
		errReader.start();
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		copy(process.getInputStream(), out);
		errReader.join();
		assertThat(process.waitFor(60, TimeUnit.SECONDS)).isTrue();
		return new ConsoleProcess(process.exitValue(),
				new String(out.toByteArray(), StandardCharsets.UTF_8),
				new String(err.toByteArray(), StandardCharsets.UTF_8).replace(System.lineSeparator(), "\n"));
	}

	private static void copy(InputStream from, ByteArrayOutputStream to) {
		byte[] buffer = new byte[8192];
		try {
			int n;
			while ((n = from.read(buffer)) != -1) {
				to.write(buffer, 0, n);
			}
		}
		catch (IOException ex) {
			throw new RuntimeException(ex);
		}
	}

	private static boolean isWindows() {
		return System.getProperty("os.name").startsWith("Windows");
	}

}
