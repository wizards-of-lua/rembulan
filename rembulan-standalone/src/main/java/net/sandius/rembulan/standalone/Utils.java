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

package net.sandius.rembulan.standalone;

import net.sandius.rembulan.ByteString;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Objects;

final class Utils {

	private Utils() {
		// not to be instantiated or extended
	}

	/** Reads the file {@code fileName}: a chunk is bytes, as in Lua. */
	public static ByteString readFile(String fileName) throws IOException {
		Objects.requireNonNull(fileName);
		return ByteString.copyOf(Files.readAllBytes(Paths.get(fileName)));
	}

	/** Reads {@code stream} to its end: a chunk is bytes, as in Lua. */
	public static ByteString readInputStream(InputStream stream) throws IOException {
		ByteArrayOutputStream baos = new ByteArrayOutputStream();
		byte[] buffer = new byte[8192];
		int n;
		while ((n = stream.read(buffer)) != -1) {
			baos.write(buffer, 0, n);
		}
		return ByteString.copyOf(baos.toByteArray());
	}

	/** The UTF-8 byte order mark, in the raw form of a byte string. */
	private static final String BYTE_ORDER_MARK = "\u00ef\u00bb\u00bf";

	/** Returns {@code s} without a UTF-8 byte order mark at its start. */
	public static ByteString skipByteOrderMark(ByteString s) {
		String raw = s.toRawString();
		if (raw.startsWith(BYTE_ORDER_MARK)) {
			return ByteString.fromRaw(raw.substring(BYTE_ORDER_MARK.length()));
		}
		else {
			return s;
		}
	}

	/** Returns {@code s} without a first line that starts with {@code #}, but with its newline. */
	public static ByteString skipLeadingShebang(ByteString s) {
		String raw = s.toRawString();
		if (raw.startsWith("#")) {
			int endOfFirstLine = raw.indexOf('\n');
			// don't skip the newline at the end of the shebang
			return endOfFirstLine >= 0
					? ByteString.fromRaw(raw.substring(endOfFirstLine))
					: ByteString.empty();
		}
		else {
			return s;
		}
	}

	/** The longest chunk id, as Lua's {@code LUA_IDSIZE} without the terminating zero. */
	private static final int ID_SIZE = 59;

	/**
	 * The name a script file is shown with in messages, as Lua's {@code luaO_chunkid} shows
	 * {@code "@file"}: a name longer than 59 bytes (in UTF-8) as {@code "..."} and its end.
	 */
	public static String chunkId(String fileName) {
		byte[] bytes = fileName.getBytes(StandardCharsets.UTF_8);
		return bytes.length <= ID_SIZE
				? fileName
				: "..." + new String(bytes, bytes.length - (ID_SIZE - 3), ID_SIZE - 3, StandardCharsets.UTF_8);
	}

	public static boolean isVerbose() {
		return System.getenv(Constants.ENV_VERBOSE) != null;
	}

	public static void logClassPath(@Nullable ClassLoader cl, String name) {
		if (isVerbose()) {
			System.err.println(name + ":");
			if (cl instanceof URLClassLoader) {
				for (URL url : ((URLClassLoader) cl).getURLs()) {
					System.err.println("\t" + url);
				}
			}
			else if (cl == null) {
				System.err.println("\t(none)");
			}
			else {
				System.err.println("\t(unknown)");
			}
		}
	}

}
