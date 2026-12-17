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

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The standalone console shows the name of a script file in messages as PUC-Lua 5.3's
 * {@code luaO_chunkid} shows {@code "@file"}: a name longer than 59 bytes as {@code "..."} and
 * its last 56 bytes (issue #163).
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class RembulanConsole_ScriptNameTest {

	@Test
	public void test_a_name_of_59_bytes_stays() {
		String name = repeat("a", 55) + ".lua";
		assertThat(Utils.chunkId(name)).isEqualTo(name);
	}

	@Test
	public void test_a_longer_name_keeps_its_end() {
		assertThat(Utils.chunkId("b" + repeat("a", 55) + ".lua")).isEqualTo("..." + repeat("a", 52) + ".lua");
	}

	/** {@code é} is two bytes: 30 of them and {@code .lua} are 64 bytes. */
	@Test
	public void test_bytes_are_counted() {
		assertThat(Utils.chunkId(repeat("\u00e9", 30) + ".lua")).isEqualTo("..." + repeat("\u00e9", 26) + ".lua");
	}

	@Test
	public void test_runtime_error() throws Exception {
		Path dir = Files.createTempDirectory("rembulan-console-" + repeat("d", 60));
		Path file = dir.resolve("script.lua");
		try {
			Files.write(file, "local x = 1\nerror('boom')".getBytes(StandardCharsets.UTF_8));
			ConsoleProcess actual = ConsoleProcess.run(file.toString());
			assertThat(actual.status).isEqualTo(1);
			assertThat(firstLine(actual.err)).isEqualTo(end(file) + ":2: boom");
		}
		finally {
			Files.deleteIfExists(file);
			Files.delete(dir);
		}
	}

	@Test
	public void test_syntax_error() throws Exception {
		Path dir = Files.createTempDirectory("rembulan-console-" + repeat("d", 60));
		Path file = dir.resolve("script.lua");
		try {
			Files.write(file, "local x = 1\nx = = 1".getBytes(StandardCharsets.UTF_8));
			ConsoleProcess actual = ConsoleProcess.run(file.toString());
			assertThat(actual.status).isEqualTo(1);
			assertThat(firstLine(actual.err)).startsWith(end(file) + ":2: ");
		}
		finally {
			Files.deleteIfExists(file);
			Files.delete(dir);
		}
	}

	/** {@code "..."} and the last 56 bytes of the name of {@code file}. */
	private static String end(Path file) {
		byte[] bytes = file.toString().getBytes(StandardCharsets.UTF_8);
		assertThat(bytes.length).isGreaterThan(59);
		return "..." + new String(bytes, bytes.length - 56, 56, StandardCharsets.UTF_8);
	}

	private static String repeat(String s, int n) {
		StringBuilder bld = new StringBuilder();
		for (int i = 0; i < n; i++) {
			bld.append(s);
		}
		return bld.toString();
	}

	private static String firstLine(String s) {
		int end = s.indexOf('\n');
		return end >= 0 ? s.substring(0, end) : s;
	}

}
