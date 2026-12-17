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

package net.sandius.rembulan.parser;

import net.sandius.rembulan.ByteString;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * A lexical error with the message of PUC-Lua's lexer, {@code message near 'text'} or
 * {@code message near <eof>}, and the line where it is.
 */
@NullMarked
public class LexicalError extends TokenMgrError {

	private final int line;
	private final boolean atEndOfInput;

	/**
	 * Constructs a new lexical error.
	 *
	 * @param message  the error message, without source information
	 * @param near  the text read, or {@code null} for an error at the end of the input
	 * @param line  the line of the error
	 */
	public LexicalError(String message, @Nullable ByteString near, int line) {
		super(message + " near " + (near != null ? "'" + text(near) + "'" : "<eof>"), LEXICAL_ERROR);
		this.line = line;
		this.atEndOfInput = near == null;
	}

	// as PUC-Lua's message shows it: up to the first zero byte
	private static String text(ByteString s) {
		int end = 0;
		while (end < s.length() && s.byteAt(end) != 0) {
			end += 1;
		}
		return s.substring(0, end).toString();
	}

	/**
	 * Returns the line of the error.
	 *
	 * @return  the line of the error
	 */
	public int line() {
		return line;
	}

	/**
	 * Returns {@code true} if the error is the end of the input, i.e., the input may be partial.
	 *
	 * @return  {@code true} if the error is at the end of the input
	 */
	public boolean isAtEndOfInput() {
		return atEndOfInput;
	}

}
