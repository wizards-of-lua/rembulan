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

package net.sandius.rembulan;

import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Static methods for parsing and generating lexical strings following the Lua lexical
 * conventions.
 */
public final class LuaFormat {

	private LuaFormat() {
		// not to be instantiated
	}

	/**
	 * The byte string representation of <b>nil</b>.
	 */
	public static final ByteString NIL = ByteString.constOf("nil");

	/**
	 * The byte string representation of <b>true</b>.
	 */
	public static final ByteString TRUE = ByteString.constOf("true");

	/**
	 * The byte string representation of <b>false</b>.
	 */
	public static final ByteString FALSE = ByteString.constOf("false");

	/**
	 * The byte string representation of infinity.
	 */
	public static final ByteString INF = ByteString.constOf("inf");

	/**
	 * The byte string representation of <i>NaN</i>. A NaN whose sign bit is set is
	 * {@code "-nan"}, as C's {@code printf} on Linux writes it.
	 */
	public static final ByteString NAN = ByteString.constOf("nan");

	private static final ByteString NEG_NAN = ByteString.constOf("-" + NAN);


	/**
	 * Byte string representation of the Lua {@code nil} type.
	 */
	public static final ByteString TYPENAME_NIL = NIL;

	/**
	 * Byte string representation of the Lua {@code boolean} type.
	 */
	public static final ByteString TYPENAME_BOOLEAN = ByteString.constOf("boolean");

	/**
	 * Byte string representation of the Lua {@code number} type.
	 */
	public static final ByteString TYPENAME_NUMBER = ByteString.constOf("number");

	/**
	 * Byte string representation of the Lua {@code string} type.
	 */
	public static final ByteString TYPENAME_STRING = ByteString.constOf("string");

	/**
	 * Byte string representation of the Lua {@code table} type.
	 */
	public static final ByteString TYPENAME_TABLE = ByteString.constOf("table");

	/**
	 * Byte string representation of the Lua {@code function} type.
	 */
	public static final ByteString TYPENAME_FUNCTION = ByteString.constOf("function");

	/**
	 * Byte string representation of the Lua {@code userdata} type.
	 */
	public static final ByteString TYPENAME_USERDATA = ByteString.constOf("userdata");

	/**
	 * Byte string representation of the Lua {@code thread} type.
	 */
	public static final ByteString TYPENAME_THREAD = ByteString.constOf("thread");

	/**
	 * Returns the Lua format string representation of the boolean value {@code b}.
	 *
	 * <p><b>Note:</b> this method returns a {@code java.lang.String}. In order to
	 * obtain a <i>byte</i> string, use {@link #toByteString(boolean)} rather than
	 * wrapping the result of this method using {@link ByteString#of(String)}.</p>
	 *
	 * @param b  the boolean value
	 * @return  string representation of {@code b}
	 */
	public static String toString(boolean b) {
		return toByteString(b).toString();
	}

	/**
	 * Returns the Lua format byte string representation of the boolean value {@code b}
	 * as a byte string.
	 *
	 * @param b  the boolean value
	 * @return  byte string representation of {@code b}
	 */
	public static ByteString toByteString(boolean b) {
		return b ? TRUE : FALSE;
	}

	/**
	 * Returns the Lua format string representation of the integer value {@code l}.
	 *
	 * <p><b>Note:</b> this method returns a {@code java.lang.String}. In order to
	 * obtain a <i>byte</i> string, use {@link #toByteString(long)} rather than
	 * wrapping the result of this method using {@link ByteString#of(String)}.</p>
	 *
	 * @param l  the integer value
	 * @return  string representation of {@code l}
	 */
	public static String toString(long l) {
		return Long.toString(l);
	}

	/**
	 * Returns the Lua format byte string representation of the integer value {@code l}.
	 *
	 * @param l  the integer value
	 * @return  byte string representation of {@code l}
	 */
	public static ByteString toByteString(long l) {
		return ByteString.of(toString(l));
	}

	/**
	 * Returns the Lua format string representation of the float value {@code f}.
	 *
	 * <p><b>Note:</b> this method returns a {@code java.lang.String}. In order to
	 * obtain a <i>byte</i> string, use {@link #toByteString(long)} rather than
	 * wrapping the result of this method using {@link ByteString#of(String)}.</p>
	 *
	 * @param f  the float value
	 * @return  string representation of {@code f}
	 */
	public static String toString(double f) {
		return toByteString(f).toString();
	}

	/** As Lua 5.3's {@code LUAI_NUMFFORMAT}: {@code %.14g} of a finite {@code f}. */
	private static String numberFormat(double f) {
		boolean negative = f < 0 || (f == 0 && 1 / f < 0);
		return (negative ? "-" : "") + formatDecimal(Math.abs(f), 'g', 14, false);
	}

	private static ByteString finiteDoubleToByteString(double f) {
		String s = numberFormat(f);
		// as Lua 5.3's tostringbuff: a float that looks like an integer gets ".0"
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c != '-' && (c < '0' || c > '9')) {
				return ByteString.of(s);
			}
		}
		return ByteString.of(s + ".0");
	}

	/**
	 * Returns the float value {@code f} as Lua 5.3's {@code io.write} writes it: as
	 * {@code %.14g}, without the {@code ".0"} that {@link #toByteString(double)} adds to a float
	 * that looks like an integer ({@code 1.0} is {@code "1"}).
	 *
	 * @param f  the float value
	 * @return  byte string representation of {@code f} for {@code io.write}
	 */
	public static ByteString toWriteByteString(double f) {
		if (Double.isNaN(f)) return nan(f);
		else if (Double.isInfinite(f)) return f > 0 ? INF : NEG_INF;
		else return ByteString.of(numberFormat(f));
	}

	/**
	 * Formats a finite, non-negative number as C's printf does with {@code %f}, {@code %e} or
	 * {@code %g}: rounding its exact binary value, ties to even.
	 *
	 * @param v  the number, finite and not negative
	 * @param spec  {@code 'f'}, {@code 'e'} or {@code 'g'}
	 * @param precision  the precision, or a negative number for the default (6)
	 * @param altForm  whether to use the alternative form ({@code #})
	 * @return  the formatted number, without a sign
	 */
	public static String formatDecimal(double v, char spec, int precision, boolean altForm) {
		switch (spec) {
			case 'f':
				return fixed(new BigDecimal(v), precision < 0 ? 6 : precision, altForm);
			case 'e': {
				int p = precision < 0 ? 6 : precision;
				return scientific(decimalOf(v, p + 1), p, altForm);
			}
			default: {
				// %g: %e or %f, whichever suits the exponent, with precision significant digits
				int p = precision < 0 ? 6 : Math.max(precision, 1);
				BigDecimal value = decimalOf(v, p);
				if (!altForm) {
					return shortG(value.round(new MathContext(p, RoundingMode.HALF_EVEN)), p);
				}
				int x = exponent(value, p);
				return p > x && x >= -4
						? fixed(value, p - 1 - x, true)
						: scientific(value, p - 1, true);
			}
		}
	}

	/**
	 * Returns {@code %g} without the alternative form of {@code rounded}, which is rounded to
	 * {@code p} significant digits already: without trailing zeros.
	 */
	private static String shortG(BigDecimal rounded, int p) {
		if (rounded.signum() == 0) {
			return "0";
		}
		int x = rounded.precision() - rounded.scale() - 1;  // the decimal exponent
		String digits = rounded.unscaledValue().toString();
		int end = digits.length();
		while (end > 1 && digits.charAt(end - 1) == '0') end--;
		digits = digits.substring(0, end);

		StringBuilder bld = new StringBuilder(24);
		if (x < -4 || x >= p) {
			bld.append(digits.charAt(0));
			if (digits.length() > 1) {
				bld.append('.').append(digits, 1, digits.length());
			}
			bld.append(x < 0 ? "e-" : "e+");
			if (Math.abs(x) < 10) bld.append('0');
			bld.append(Math.abs(x));
		}
		else if (x >= 0) {
			if (digits.length() > x + 1) {
				bld.append(digits, 0, x + 1).append('.').append(digits, x + 1, digits.length());
			}
			else {
				bld.append(digits);
				for (int i = digits.length(); i <= x; i++) bld.append('0');
			}
		}
		else {
			bld.append("0.");
			for (int i = -1; i > x; i--) bld.append('0');
			bld.append(digits);
		}
		return bld.toString();
	}

	private static final long[] POWERS_OF_TEN = {
			1L, 10L, 100L, 1000L, 10000L, 100000L, 1000000L, 10000000L, 100000000L, 1000000000L,
			10000000000L, 100000000000L, 1000000000000L, 10000000000000L, 100000000000000L,
			1000000000000000L, 10000000000000000L, 100000000000000000L, 1000000000000000000L };

	/**
	 * Returns a decimal that rounds to {@code significantDigits} digits (ties to even) as the
	 * exact binary value of {@code v} does: Java's shortest decimal of {@code v} if that is
	 * certain, else the exact value, which takes much longer to round.
	 *
	 * <p>The shortest decimal of a normal number (at most 17 significant digits) differs from the
	 * exact value by at most half an ulp of {@code v}, which is less than 12 units of its 17th significant digit. Up
	 * to 15 significant digits, both round alike if the shortest decimal has no more digits, or
	 * if its digits that the rounding drops are further than that from a midpoint.</p>
	 */
	private static BigDecimal decimalOf(double v, int significantDigits) {
		// a subnormal number has fewer significant bits: its shortest decimal can be far off
		if (significantDigits > 15 || !(Math.abs(v) >= Double.MIN_NORMAL) || Double.isInfinite(v)) {
			return new BigDecimal(v);
		}
		BigDecimal shortest = BigDecimal.valueOf(v);
		int precision = shortest.precision();
		if (precision <= significantDigits) {
			return shortest;
		}
		if (precision <= 18) {
			int dropped = precision - significantDigits;
			long tail = shortest.unscaledValue().longValue() % POWERS_OF_TEN[dropped];
			// the distance of the dropped digits from the midpoint, in units of the 17th digit
			double fromMidpoint = Math.abs(2 * tail - POWERS_OF_TEN[dropped]) / 2.0
					* Math.pow(10, 17 - precision);
			if (fromMidpoint > 25) {
				return shortest;
			}
		}
		return new BigDecimal(v);
	}

	private static String fixed(BigDecimal v, int precision, boolean altForm) {
		String s = v.setScale(precision, RoundingMode.HALF_EVEN).toPlainString();
		return altForm && precision == 0 ? s + "." : s;
	}

	private static String scientific(BigDecimal v, int precision, boolean altForm) {
		int x = exponent(v, precision + 1);
		String digits = v.signum() == 0
				? "0"
				: v.round(new MathContext(precision + 1, RoundingMode.HALF_EVEN)).unscaledValue().toString();
		// the rounded digits, without trailing zeros BigDecimal may have dropped
		StringBuilder bld = new StringBuilder(padWithZeros(digits, precision + 1).substring(0, precision + 1));
		if (precision > 0 || altForm) {
			bld.insert(1, '.');
		}
		bld.append(x < 0 ? "e-" : "e+");
		String exp = Integer.toString(Math.abs(x));
		if (exp.length() < 2) {
			bld.append('0');
		}
		return bld.append(exp).toString();
	}

	/** The decimal exponent of the number after rounding it to the given significant digits. */
	private static int exponent(BigDecimal v, int significantDigits) {
		if (v.signum() == 0) {
			return 0;
		}
		BigDecimal rounded = v.round(new MathContext(significantDigits, RoundingMode.HALF_EVEN));
		return rounded.precision() - rounded.scale() - 1;
	}

	private static String padWithZeros(String s, int width) {
		StringBuilder bld = new StringBuilder(s);
		while (bld.length() < width) {
			bld.append('0');
		}
		return bld.toString();
	}

	private static final ByteString NEG_INF = ByteString.constOf("-" + INF);

	private static ByteString nan(double f) {
		return Double.doubleToRawLongBits(f) < 0 ? NEG_NAN : NAN;
	}

	/**
	 * Returns the Lua format byte string representation of the float value {@code f}.
	 *
	 * @param f  the float value
	 * @return  byte string representation of {@code f}
	 */
	public static ByteString toByteString(double f) {
		if (Double.isNaN(f)) return nan(f);
		else if (Double.isInfinite(f)) return f > 0 ? INF : NEG_INF;
		else return finiteDoubleToByteString(f);
	}

	private static int hexValue(int c) {
		if (c >= '0' && c <= '9') {
			return c - (int) '0';
		}
		else if (c >= 'a' && c <= 'f') {
			return 10 + c - (int) 'a';
		}
		else if (c >= 'A' && c <= 'F') {
			return 10 + c - (int) 'A';
		}
		else {
			return -1;
		}
	}

	/** As C's {@code isspace}: the space and the characters from {@code \t} to {@code \r}. */
	private static boolean isSpace(char c) {
		return c == ' ' || (c >= '\t' && c <= '\r');
	}

	private static boolean isDigit(char c) {
		return c >= '0' && c <= '9';
	}

	private static int skipSpace(String s, int i) {
		while (i < s.length() && isSpace(s.charAt(i))) i++;
		return i;
	}

	private static boolean isHexPrefix(String s, int i) {
		return i + 1 < s.length() && s.charAt(i) == '0'
				&& (s.charAt(i + 1) == 'x' || s.charAt(i + 1) == 'X');
	}

	/**
	 * Parses the string {@code s} as an integer according to the Lua lexer rules.
	 * When {@code s} is not an integer numeral, throws a {@link NumberFormatException}.
	 *
	 * <p>As Lua 5.3's {@code l_str2int}: an optional sign, then decimal digits or {@code 0x}
	 * and hexadecimal digits (at least one). A hexadecimal numeral wraps around; a decimal one
	 * that does not fit is no integer numeral (it is a float numeral).</p>
	 *
	 * <p>This method ignores leading and trailing whitespace in {@code s} (as C's
	 * {@code isspace}).</p>
	 *
	 * @param s  string to be parsed, must not be {@code null}
	 * @return  the integer value represented by {@code s}
	 *
	 * @throws NullPointerException  if {@code s} is {@code null}
	 * @throws NumberFormatException  if {@code s} is not a valid Lua format string representing
	 *                                an integer value
	 */
	public static long parseInteger(String s) throws NumberFormatException {
		int i = skipSpace(s, 0);
		boolean negative = false;
		if (i < s.length() && (s.charAt(i) == '-' || s.charAt(i) == '+')) {
			negative = s.charAt(i) == '-';
			i++;
		}
		long value = 0;
		int digits = 0;
		if (isHexPrefix(s, i)) {
			for (i += 2; i < s.length() && hexValue(s.charAt(i)) >= 0; i++, digits++) {
				value = value << 4 | hexValue(s.charAt(i));  // wraps around, as in Lua
			}
			value = negative ? -value : value;
		}
		else {
			// accumulate negatively, so that the minimum integer fits too
			for (; i < s.length() && isDigit(s.charAt(i)); i++, digits++) {
				int d = s.charAt(i) - '0';
				if (value < (Long.MIN_VALUE + d) / 10) {
					throw new NumberFormatException("Integer overflow: \"" + s + "\"");
				}
				value = value * 10 - d;
			}
			if (!negative) {
				if (value == Long.MIN_VALUE) {
					throw new NumberFormatException("Integer overflow: \"" + s + "\"");
				}
				value = -value;
			}
		}
		if (digits == 0 || skipSpace(s, i) != s.length()) {
			throw new NumberFormatException("Not an integer numeral: \"" + s + "\"");
		}
		return value;
	}

	/**
	 * Parses the string {@code s} as a float according to the Lua lexer rules.
	 * When {@code s} is not a float numeral, throws a {@link NumberFormatException}.
	 *
	 * <p>As Lua 5.3's {@code l_str2d}: an optional sign, then a decimal numeral (digits with an
	 * optional decimal point, at least one digit, and an optional exponent {@code e}) or
	 * {@code 0x} and a hexadecimal one (with the exponent {@code p}). Nothing else: no
	 * {@code inf} or {@code nan}, and none of Java's suffixes such as {@code f} or
	 * {@code d}.</p>
	 *
	 * <p>This method ignores leading and trailing whitespace in {@code s} (as C's
	 * {@code isspace}).</p>
	 *
	 * @param s  the string to be parsed, must not be {@code null}
	 * @return  the float value represented by {@code s}
	 *
	 * @throws NullPointerException  if {@code s} is {@code null}
	 * @throws NumberFormatException  if {@code s} is not a valid Lua format string representing
	 *                                a float value
	 */
	public static double parseFloat(String s) throws NumberFormatException {
		int start = skipSpace(s, 0);
		int i = start;
		if (i < s.length() && (s.charAt(i) == '-' || s.charAt(i) == '+')) i++;
		boolean hex = isHexPrefix(s, i);
		if (hex) i += 2;
		int digits = 0;
		for (; i < s.length() && (hex ? hexValue(s.charAt(i)) >= 0 : isDigit(s.charAt(i))); i++) {
			digits++;
		}
		if (i < s.length() && s.charAt(i) == '.') {
			for (i++; i < s.length() && (hex ? hexValue(s.charAt(i)) >= 0 : isDigit(s.charAt(i))); i++) {
				digits++;
			}
		}
		if (digits == 0) {
			throw new NumberFormatException("Not a number: " + s);
		}
		boolean exponent = false;
		if (i < s.length() && (hex ? "pP" : "eE").indexOf(s.charAt(i)) >= 0) {
			int e = i + 1;
			if (e < s.length() && (s.charAt(e) == '-' || s.charAt(e) == '+')) e++;
			if (e < s.length() && isDigit(s.charAt(e))) {
				while (e < s.length() && isDigit(s.charAt(e))) e++;
				i = e;
				exponent = true;
			}
			// else: as strtod, the exponent mark is not part of the numeral (and then not the end)
		}
		if (skipSpace(s, i) != s.length()) {
			throw new NumberFormatException("Not a number: " + s);
		}
		String numeral = s.substring(start, i);
		// Java's syntax is a superset of what is left: a hexadecimal float needs its exponent
		return Double.parseDouble(hex && !exponent ? numeral + "p0" : numeral);
	}

	/**
	 * Parses {@code s} as an integer following the Lua lexer rules. When {@code s} is
	 * an integer numeral, returns its value boxed as a {@link Long}. Otherwise, returns
	 * {@code null}.
	 *
	 * <p>This is a variant of {@link #parseInteger(String)} that signals invalid input
	 * by returning {@code null} rather than throwing a {@code NumberFormatException}.</p>
	 *
	 * @param s  the string to be parsed, must not be {@code null}
	 * @return  the (boxed) integer value represented by {@code s} if {@code s} is an integer
	 *          numeral; {@code null} otherwise
	 *
	 * @throws NullPointerException  if {@code s} is {@code null}
	 */
	public static @Nullable Long tryParseInteger(String s) {
		try {
			return parseInteger(s);
		}
		catch (NumberFormatException ex) {
			return null;
		}
	}

	/**
	 * Parses {@code s} as a float following the Lua lexer rules. When {@code s} is
	 * a float numeral, returns its value boxed as a {@link Double}. Otherwise, returns
	 * {@code null}.
	 *
	 * <p>This is a variant of {@link #parseFloat(String)} that signals invalid input
	 * by returning {@code null} rather than throwing a {@code NumberFormatException}.</p>
	 *
	 * @param s  the string to be parsed, must not be {@code null}
	 * @return  the (boxed) float value represented by {@code s} if {@code s} is an float
	 *          numeral; {@code null} otherwise
	 *
	 * @throws NullPointerException  if {@code s} is {@code null}
	 */
	public static @Nullable Double tryParseFloat(String s) {
		try {
			return parseFloat(s);
		}
		catch (NumberFormatException ex) {
			return null;
		}
	}

	/**
	 * Parses {@code s} as a number following the Lua lexer rules. When {@code s} is
	 * a numeral, returns its value boxed either as a {@link Long} (for integer numerals)
	 * or a {@link Double} (for float numerals). Otherwise, returns {@code null}.
	 *
	 * <p>Note an integer numeral is also a float numeral, but not all float numerals are
	 * integer numerals. This method returns the "most canonical" representation of the numeric
	 * value represented by {@code s}: it first tries to parse {@code s} as an integer,
	 * attempting to parse {@code s} as a float only when {@code s} is not an integer numeral.</p>
	 *
	 * @param s  the string to be parsed, must not be {@code null}
	 * @return  the numeric value represented by {@code s}, or {@code null} if {@code s}
	 *          is not a numeral
	 */
	public static @Nullable Number tryParseNumeral(String s) {
		Long l = tryParseInteger(s);
		return l != null ? l : (Number) tryParseFloat(s);
	}

	/**
	 * The '\a' character.
	 */
	public static final char CHAR_BELL = 0x07;

	/**
	 * The '\v' character.
	 */
	public static final char CHAR_VERTICAL_TAB = 0x0b;

	private static boolean isASCIIPrintable(char c) {
		// ASCII printable character range
		return c >= 32 && c < 127;
	}

	private static int shortEscape(char c) {
		switch (c) {
			case CHAR_BELL: return 'a';
			case '\b': return 'b';
			case '\f': return 'f';
			case '\n': return 'n';
			case '\r': return 'r';
			case '\t': return 't';
			case CHAR_VERTICAL_TAB: return 'v';
			case '"': return '"';
			case '\\': return '\\';
			default: return -1;
		}
	}

	private static char toHex(int i) {
		// i must be between 0x0 and 0xf
		return i < 0xa ? (char) ((int) '0' + i) : (char) ((int) 'a' + i - 0xa);
	}

	/**
	 * Returns a string {@code esc} formed from the character sequence {@code s} such that
	 * when {@code esc} is read by a Lua lexer as a string literal, it evaluates to a string equal
	 * to {@code s}. The resulting string is enclosed in double quotes ({@code "}).
	 *
	 * @param s  the character sequence to escape, must not be {@code null}
	 * @return  a Lua string literal representing {@code s}
	 *
	 * @throws NullPointerException  if {@code s} is {@code null}
	 */
	public static String escape(CharSequence s) {
		Objects.requireNonNull(s);

		StringBuilder bld = new StringBuilder();
		bld.append('"');

		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);

			if (c != '\\' && c != '"' && isASCIIPrintable(c)) {
				bld.append(c);
			}
			else {
				// escaping
				bld.append('\\');

				int esc = shortEscape(c);

				if (esc != -1) {
					bld.append((char) esc);
				}
				else {
					if ((int) c <= 0xff) {
						bld.append('x');
						bld.append(toHex(((int) c >>> 4) & 0xf));
						bld.append(toHex((int) c & 0xf));
					}
					else {
						bld.append(Integer.toString((int) c));
					}
				}
			}
		}

		bld.append('"');
		return bld.toString();
	}

	/**
	 * Returns a string {@code esc} formed from the byte string {@code s} such that
	 * when {@code esc} is read by a Lua lexer as a string literal, it evaluates to
	 * a byte string equal to {@code s}. The resulting string is enclosed in double quotes
	 * ({@code "}).
	 *
	 * @param byteString  the byte sequence sequence to escape, must not be {@code null}
	 * @return  a Lua string literal representing {@code s}
	 *
	 * @throws NullPointerException  if {@code s} is {@code null}
	 */
	public static String escape(ByteString byteString) {
		return escape(byteString.toRawString());
	}

	private static final Set<String> keywords;

	static {
		Set<String> ks = new HashSet<>();
		Collections.addAll(ks,
				"and", "break", "do", "else", "elseif", "end", "false", "for",
				"function", "goto", "if", "in", "local", "nil", "not", "or",
				"repeat", "return", "then", "true", "until", "while");
		keywords = Collections.unmodifiableSet(ks);
	}

	/**
	 * Returns {@code true} iff the string {@code s} is a keyword in Lua.
	 * 
	 * <p>A keyword in Lua is one of the following strings:
	 * {@code "and"}, {@code "break"}, {@code "do"}, {@code "else"}, {@code "elseif"},
	 * {@code "end"}, {@code "false"}, {@code "for"}, {@code "function"}, {@code "goto"},
	 * {@code "if"}, {@code "in"}, {@code "local"}, {@code "nil"}, {@code "not"},
	 * {@code "or"}, {@code "repeat"}, {@code "return"}, {@code "then"}, {@code "true"},
	 * {@code "until"}, {@code "while"}.</p>
	 *
	 * @param s  the string to be examined, may be {@code null}
	 * @return  {@code true} if {@code s} is a Lua keyword; {@code false} otherwise
	 */
	public static boolean isKeyword(@Nullable String s) {
		return s != null && keywords.contains(s);
	}

	/**
	 * Returns {@code true} iff the string {@code s} is a valid Lua name.
	 *
	 * <p>According to §3.1 of the Lua Reference Manual,</p>
	 *
	 * <blockquote>
	 *     Names (also called identifiers) in Lua can be any string of letters, digits,
	 *     and underscores, not beginning with a digit and not being a reserved word.
	 * </blockquote>
	 *
	 * <p>This implementation treats letters as characters in the ranges
	 * {@code 'a'}...{@code 'z'} and {@code 'A'}...{@code 'Z'}, and numbers as characters in
	 * the range {@code '0'}...{@code '9'}.</p>
	 *
	 * @param s  the string to be checked for being a valid name, may be {@code null}
	 * @return  {@code true} if {@code s} is a valid name in Lua; {@code false} otherwise
	 */
	public static boolean isValidName(@Nullable String s) {
		if (s == null || s.isEmpty() || isKeyword(s)) {
			return false;
		}

		char c = s.charAt(0);

		if ((c < 'a' || c > 'z') && (c < 'A' || c > 'Z') && (c != '_')) return false;

		for (int i = 1; i < s.length(); i++) {
			c = s.charAt(i);
			if ((c < 'a' || c > 'z') && (c < 'A' || c > 'Z') && (c != '_') && (c < '0' || c > '9')) return false;
		}

		return true;
	}


}
