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

import net.sandius.rembulan.ByteString;
import net.sandius.rembulan.LuaRuntimeException;
import org.jspecify.annotations.Nullable;

import java.nio.ByteOrder;
import java.util.Objects;

/**
 * The format string of {@code string.pack}, {@code string.unpack} and {@code string.packsize},
 * read one option after the other as Lua 5.3 reads it ({@code getoption} and {@code getdetails}
 * in {@code lstrlib.c}), with its messages.
 *
 * <p>The native sizes are those of PUC-Lua on a 64-bit system ({@code h} 2 bytes, {@code i} 4,
 * {@code l}, {@code j}, {@code T} and {@code s} 8), the native byte order is the platform's,
 * and the native alignment ({@code !} without a size) is 8. As in Lua, the format ends at
 * its first zero byte.</p>
 */
final class PackFormat {

	enum Kind {
		/** Signed integer. */
		INT,
		/** Unsigned integer. */
		UINT,
		/** Floating-point number. */
		FLOAT,
		/** String of a fixed length ({@code cn}). */
		CHAR,
		/** String after its length ({@code sn}). */
		STRING,
		/** Zero-terminated string. */
		ZSTR,
		/** A byte of padding ({@code x}). */
		PADDING,
		/** Padding up to the alignment of the next option ({@code Xop}). */
		PADDALIGN,
		/** Space, byte order or maximum alignment. */
		NOP
	}

	/** The largest size of an integer. */
	static final int MAX_INT_SIZE = 16;

	/** The size of a Lua integer. */
	static final int INTEGER_SIZE = 8;

	/** The size of a result as Lua limits it ({@code MAXSIZE}: {@code INT_MAX}). */
	static final long MAX_SIZE = Integer.MAX_VALUE;

	private static final int NATIVE_ALIGN = 8;
	private static final boolean NATIVE_LITTLE = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;

	private final ByteString format;
	private final String functionName;
	private int index;

	private boolean little = NATIVE_LITTLE;
	private int maxAlign = 1;

	private @Nullable Kind kind;
	private int size;
	private int toAlign;

	PackFormat(ByteString format, String functionName) {
		this.format = Objects.requireNonNull(format);
		this.functionName = Objects.requireNonNull(functionName);
	}

	boolean hasNext() {
		return index < format.length() && format.byteAt(index) != 0;
	}

	/**
	 * Reads the next option for an item at {@code position} of the packed string, which tells
	 * how many bytes of padding it needs for its alignment.
	 */
	void next(long position) {
		kind = option();
		int align = size;
		if (kind == Kind.PADDALIGN) {
			// 'X' gets its alignment from the next option, which is otherwise ignored
			int ownSize = size;
			if (!hasNext() || option() == Kind.CHAR || size == 0) {
				throw new BadArgumentException(1, functionName, "invalid next option for option 'X'");
			}
			align = size;
			size = ownSize;
		}
		if (align <= 1 || kind == Kind.CHAR) {
			toAlign = 0;
		}
		else {
			if (align > maxAlign) {
				align = maxAlign;
			}
			if ((align & (align - 1)) != 0) {
				throw new BadArgumentException(1, functionName, "format asks for alignment not power of 2");
			}
			toAlign = (align - (int) (position & (align - 1))) & (align - 1);
		}
	}

	/** The kind of the current option. */
	@Nullable Kind kind() {
		return kind;
	}

	/** The size of the current option: of an integer, a float, a fixed string or a length. */
	int size() {
		return size;
	}

	/** The bytes of padding before the current option. */
	int toAlign() {
		return toAlign;
	}

	/** {@code true} if the current byte order is little endian. */
	boolean isLittleEndian() {
		return little;
	}

	private Kind option() {
		int opt = format.byteAt(index++) & 0xff;
		size = 0;
		switch (opt) {
			case 'b': size = 1; return Kind.INT;
			case 'B': size = 1; return Kind.UINT;
			case 'h': size = 2; return Kind.INT;
			case 'H': size = 2; return Kind.UINT;
			case 'l': size = 8; return Kind.INT;
			case 'L': size = 8; return Kind.UINT;
			case 'j': size = INTEGER_SIZE; return Kind.INT;
			case 'J': size = INTEGER_SIZE; return Kind.UINT;
			case 'T': size = 8; return Kind.UINT;
			case 'f': size = 4; return Kind.FLOAT;
			case 'd': size = 8; return Kind.FLOAT;
			case 'n': size = 8; return Kind.FLOAT;
			case 'i': size = numberWithLimit(4); return Kind.INT;
			case 'I': size = numberWithLimit(4); return Kind.UINT;
			case 's': size = numberWithLimit(8); return Kind.STRING;
			case 'c':
				size = number(-1);
				if (size == -1) {
					throw new LuaRuntimeException("missing size for format option 'c'");
				}
				return Kind.CHAR;
			case 'z': return Kind.ZSTR;
			case 'x': size = 1; return Kind.PADDING;
			case 'X': return Kind.PADDALIGN;
			case ' ': break;
			case '<': little = true; break;
			case '>': little = false; break;
			case '=': little = NATIVE_LITTLE; break;
			case '!': maxAlign = numberWithLimit(NATIVE_ALIGN); break;
			default:
				// as Lua's "%c": a byte that isn't printable as its code
				String c = opt >= 0x20 && opt < 0x7f ? String.valueOf((char) opt) : "<\\" + opt + ">";
				throw new LuaRuntimeException("invalid format option '" + c + "'");
		}
		return Kind.NOP;
	}

	private boolean isDigit() {
		if (index < format.length()) {
			byte b = format.byteAt(index);
			return b >= '0' && b <= '9';
		}
		else {
			return false;
		}
	}

	private int number(int defaultValue) {
		if (!isDigit()) {
			return defaultValue;
		}
		int a = 0;
		do {
			a = a * 10 + (format.byteAt(index++) - '0');
		} while (isDigit() && a <= (MAX_SIZE - 9) / 10);
		return a;
	}

	private int numberWithLimit(int defaultValue) {
		int n = number(defaultValue);
		if (n > MAX_INT_SIZE || n <= 0) {
			throw new LuaRuntimeException("integral size (" + n + ") out of limits [1," + MAX_INT_SIZE + "]");
		}
		return n;
	}

}
