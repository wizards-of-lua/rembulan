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

package net.sandius.rembulan.parser.ast;

import net.sandius.rembulan.ByteString;
import net.sandius.rembulan.ByteStringBuilder;
import net.sandius.rembulan.LuaFormat;

import java.util.Objects;

public class StringLiteral extends Literal {

	private final ByteString value;

	private StringLiteral(ByteString value) {
		this.value = value;
	}

	private static int decValueOf(int c) {
		return c >= '0' && c <= '9' ? c - (int) '0' : -1;
	}

	private static int hexValueOf(int c) {
		return c >= '0' && c <= '9'
				? c - (int) '0'
				: (c >= 'a' && c <= 'f'
						? 10 + c - (int) 'a'
						: (c >= 'A' && c <= 'F'
								? 10 + c - (int) 'A'
								: -1));
	}

	private static int hexValueAt(byte[] bytes, int i) {
		return i < bytes.length ? hexValueOf(bytes[i]) : -1;
	}

	/** As Lua's {@code lisspace}: the space and the characters from {@code \t} to {@code \r}. */
	private static boolean isSpace(int c) {
		return c == ' ' || (c >= '\t' && c <= '\r');
	}

	private static boolean isNewline(int c) {
		return c == '\n' || c == '\r';
	}

	/**
	 * Returns the index after the line break at {@code i}: {@code \n\r} and {@code \r\n} are
	 * one line break, as in Lua.
	 */
	private static int skipNewline(byte[] bytes, int i) {
		byte c = bytes[i++];
		if (i < bytes.length && isNewline(bytes[i]) && bytes[i] != c) {
			i += 1;
		}
		return i;
	}

	/**
	 * Appends the UTF-8 sequence of {@code x} (0 to 0x10FFFF) as PUC-Lua 5.3's {@code luaO_utf8esc}
	 * makes it: surrogates, which aren't Unicode characters, are encoded as they are.
	 */
	private static void appendUtf8Escape(ByteStringBuilder builder, int x) {
		if (x < 0x80) {
			builder.append((byte) x);
			return;
		}
		byte[] buf = new byte[6];
		int n = 0;  // continuation bytes, from the last one backwards
		int mfb = 0x3f;  // the maximum that fits into the first byte
		do {
			buf[5 - n++] = (byte) (0x80 | (x & 0x3f));
			x >>>= 6;
			mfb >>= 1;
		} while (x > mfb);
		buf[5 - n] = (byte) ((~mfb << 1) | x);
		for (int i = 5 - n; i < 6; i++) {
			builder.append(buf[i]);
		}
	}

	/**
	 * Thrown when a string literal is not valid, with the message of PUC-Lua's lexer.
	 */
	public static class InvalidLiteralException extends IllegalArgumentException {

		private final ByteString near;
		private final int lines;

		/**
		 * Constructs a new exception.
		 *
		 * @param message  the error message
		 * @param near  the text read up to the error, or {@code null} at the end of the literal
		 * @param lines  the number of line breaks before the error
		 */
		public InvalidLiteralException(String message, ByteString near, int lines) {
			super(message);
			this.near = near;
			this.lines = lines;
		}

		/**
		 * Returns the text that PUC-Lua's lexer shows with the error ({@code near 'text'}):
		 * the literal as read up to the error, with the escape sequences before it replaced;
		 * {@code null} if the literal ends before its closing quotation mark, i.e., at the end
		 * of the input ({@code near <eof>}).
		 *
		 * @return  the text read up to the error, or {@code null} at the end of the literal
		 */
		public ByteString near() {
			return near;
		}

		/**
		 * Returns the number of line breaks in the literal before the error.
		 *
		 * @return  the number of line breaks before the error
		 */
		public int lines() {
			return lines;
		}

	}

	/**
	 * Returns the value of the string literal {@code s}, read as PUC-Lua's lexer reads it: from
	 * the opening quotation mark to the closing one.
	 */
	private static ByteString stringValueOf(ByteString s) {
		byte[] bytes = s.getBytes();
		if (bytes.length == 0) throw new IllegalArgumentException("string is empty");

		final byte qmark = bytes[0];

		// as PUC-Lua's buffer: the quotation mark and the characters read, an escape sequence
		// as it is until it has been read (for error messages), then its value
		ByteStringBuilder bld = new ByteStringBuilder();
		bld.append(qmark);

		int lines = 0;  // the line breaks read
		int i = 1;

		for (;;) {
			if (i == bytes.length) {
				throw new InvalidLiteralException("unfinished string", null, lines);
			}

			int c = bytes[i];

			if (c == qmark) {
				break;
			}
			else if (isNewline(c)) {
				throw new InvalidLiteralException("unfinished string", bld.toByteString(), lines);
			}
			else if (c != '\\') {
				bld.append(bytes[i++]);
				continue;
			}

			// escaped character

			final int start = bld.length();
			bld.append(bytes[i++]);

			if (i == bytes.length) {
				// unfinished
				continue;
			}

			c = bytes[i];

			if (decValueOf(c) != -1) {
				// decimal char specification: at most three such characters
				int dec = 0;
				for (int j = 0; j < 3 && i < bytes.length && decValueOf(bytes[i]) != -1; j++) {
					dec = dec * 10 + decValueOf(bytes[i]);
					bld.append(bytes[i++]);
				}

				if (dec > 255) {
					throw escapeError("decimal escape too large", bld, bytes, i, lines);
				}

				bld.setLength(start);
				bld.append((byte) dec);
			}
			else if (c == 'x') {
				// hexadecimal escape: two digits
				int hex = 0;
				for (int j = 0; j < 2; j++) {
					bld.append(bytes[i++]);
					int digit = hexValueAt(bytes, i);
					if (digit == -1) {
						throw escapeError("hexadecimal digit expected", bld, bytes, i, lines);
					}
					hex = (hex << 4) + digit;
				}
				i += 1;

				bld.setLength(start);
				bld.append((byte) hex);
			}
			else if (c == 'u') {
				// UTF-8 escape: hexadecimal digits in braces
				bld.append(bytes[i++]);
				if (i == bytes.length || bytes[i] != '{') {
					throw escapeError("missing '{'", bld, bytes, i, lines);
				}

				bld.append(bytes[i++]);
				int value = hexValueAt(bytes, i);
				if (value == -1) {
					throw escapeError("hexadecimal digit expected", bld, bytes, i, lines);
				}

				bld.append(bytes[i++]);
				int digit;
				while ((digit = hexValueAt(bytes, i)) != -1) {
					// as in PUC-Lua 5.3: values up to 0x10FFFF (5.4 allows up to 0x7FFFFFFF)
					value = (value << 4) + digit;
					if (value > 0x10FFFF) {
						throw escapeError("UTF-8 value too large", bld, bytes, i, lines);
					}
					bld.append(bytes[i++]);
				}

				if (i == bytes.length || bytes[i] != '}') {
					throw escapeError("missing '}'", bld, bytes, i, lines);
				}
				i += 1;

				bld.setLength(start);
				appendUtf8Escape(bld, value);
			}
			else if (c == 'z') {
				// skip subsequent whitespace, line breaks included
				i += 1;
				while (i < bytes.length && isSpace(bytes[i])) {
					if (isNewline(bytes[i])) {
						i = skipNewline(bytes, i);
						lines += 1;
					}
					else {
						i += 1;
					}
				}

				bld.setLength(start);
			}
			else if (isNewline(c)) {
				i = skipNewline(bytes, i);
				lines += 1;

				bld.setLength(start);
				bld.append((byte) '\n');
			}
			else {
				final char d;
				switch (c) {
					case 'a': d = LuaFormat.CHAR_BELL; break;
					case 'b': d = '\b'; break;
					case 'f': d = '\f'; break;
					case 'n': d = '\n'; break;
					case 'r': d = '\r'; break;
					case 't': d = '\t'; break;
					case 'v': d = LuaFormat.CHAR_VERTICAL_TAB; break;
					case '\\': d = '\\'; break;
					case '\'': d = '\''; break;
					case '"': d = '"'; break;
					default:
						throw escapeError("invalid escape sequence", bld, bytes, i, lines);
				}
				i += 1;

				bld.setLength(start);
				bld.append((byte) d);
			}
		}

		// without the quotation mark
		return bld.toByteString().substring(1, bld.length());
	}

	/**
	 * Returns the exception for an escape sequence that is not valid at the index {@code i}: as in
	 * PUC-Lua, the message shows the text read, the character at {@code i} included.
	 */
	private static InvalidLiteralException escapeError(String message, ByteStringBuilder bld, byte[] bytes,
			int i, int lines) {

		if (i < bytes.length) {
			bld.append(bytes[i]);
		}
		return new InvalidLiteralException(message, bld.toByteString(), lines);
	}

	/**
	 * Returns the literal of the string literal {@code s} as it is in the source code, from the
	 * opening quotation mark to the closing one.
	 *
	 * @param s  the string literal, must not be {@code null}
	 * @return  the literal
	 *
	 * @throws InvalidLiteralException  if {@code s} is not a valid string literal (with the
	 *                                  message of PUC-Lua's lexer)
	 */
	public static StringLiteral fromString(ByteString s) {
		return new StringLiteral(stringValueOf(s));
	}

	@Deprecated
	public static StringLiteral fromString(String s) {
		return fromString(ByteString.of(s));
	}

	/**
	 * Returns the literal of a long bracket: {@code s} as it is, without escapes.
	 *
	 * @param s  the bytes between the brackets, must not be {@code null}
	 * @return  the literal
	 */
	public static StringLiteral verbatim(ByteString s) {
		return new StringLiteral(Objects.requireNonNull(s));
	}

	@Deprecated
	public static StringLiteral verbatim(String s) {
		return verbatim(ByteString.of(s));
	}

	public static StringLiteral fromName(Name n) {
		return new StringLiteral(ByteString.of(n.value()));
	}

	public ByteString value() {
		return value;
	}

	@Override
	public Literal accept(Transformer tf) {
		return tf.transform(this);
	}

}
