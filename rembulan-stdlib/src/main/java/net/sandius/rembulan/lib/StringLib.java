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
 *
 * --
 * Portions of this file are licensed under the Lua license. For Lua
 * licensing details, please visit
 *
 *     http://www.lua.org/license.html
 *
 * Copyright (C) 1994-2016 Lua.org, PUC-Rio.
 *
 * Permission is hereby granted, free of charge, to any person obtaining
 * a copy of this software and associated documentation files (the
 * "Software"), to deal in the Software without restriction, including
 * without limitation the rights to use, copy, modify, merge, publish,
 * distribute, sublicense, and/or sell copies of the Software, and to
 * permit persons to whom the Software is furnished to do so, subject to
 * the following conditions:
 *
 * The above copyright notice and this permission notice shall be
 * included in all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 * EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF
 * MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.
 * IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY
 * CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT,
 * TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE
 * SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package net.sandius.rembulan.lib;

import net.sandius.rembulan.ByteString;
import net.sandius.rembulan.Conversions;
import net.sandius.rembulan.LuaFormat;
import net.sandius.rembulan.LuaRuntimeException;
import net.sandius.rembulan.Metatables;
import net.sandius.rembulan.PlainValueTypeNamer;
import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.impl.NonsuspendableFunctionException;
import net.sandius.rembulan.runtime.AbstractFunction0;
import net.sandius.rembulan.runtime.Dispatch;
import net.sandius.rembulan.runtime.ExecutionContext;
import net.sandius.rembulan.runtime.IllegalOperationAttemptException;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.runtime.ResolvedControlThrowable;
import net.sandius.rembulan.runtime.UnresolvedControlThrowable;
import net.sandius.rembulan.runtime.WorkMeter;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * <p>This library provides generic functions for string manipulation, such as finding
 * and extracting substrings, and pattern matching. When indexing a string in Lua,
 * the first character is at position 1 (not at 0, as in C). Indices are allowed to be negative
 * and are interpreted as indexing backwards, from the end of the string. Thus, the last character
 * is at position -1, and so on.</p>
 *
 * <p>The string library provides all its functions inside the table {@code string}. It also sets
 * a metatable for strings where the {@code __index} field points to the {@code string} table.
 * Therefore, you can use the string functions in object-oriented style. For instance,
 * {@code string.byte(s,i)} can be written as {@code s:byte(i)}.</p>
 *
 * <p>The string library assumes one-byte character encodings.</p>
 */
public final class StringLib {

	static final LuaFunction BYTE = new Byte();
	static final LuaFunction CHAR = new Char();
	static final LuaFunction DUMP = new Dump();
	static final LuaFunction FIND = new Find();
	static final LuaFunction FORMAT = new Format();
	static final LuaFunction GMATCH = new GMatch();
	static final LuaFunction GSUB = new GSub();
	static final LuaFunction LEN = new Len();
	static final LuaFunction LOWER = new Lower();
	static final LuaFunction MATCH = new Match();
	static final LuaFunction PACK = new Pack();
	static final LuaFunction PACKSIZE = new PackSize();
	static final LuaFunction REP = new Rep();
	static final LuaFunction REVERSE = new Reverse();
	static final LuaFunction SUB = new Sub();
	static final LuaFunction UNPACK = new Unpack();
	static final LuaFunction UPPER = new Upper();


	/**
	 * Returns the function {@code string.byte}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code string.byte (s [, i [, j]])}
	 *
	 * <p>Returns the internal numeric codes of the characters
	 * {@code s[i]}, {@code s[i+1]}, ..., {@code s[j]}. The default value for {@code i} is 1;
	 * the default value for {@code j} is {@code i}. These indices are corrected following
	 * the same rules of function {@link #sub() <code>string.sub</code>}.</p>
	 *
	 * <p>Numeric codes are not necessarily portable across platforms.</p>
	 * </blockquote>
	 *
	 * @return  the {@code string.byte} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-string.byte">
	 *     the Lua 5.3 Reference Manual entry for <code>string.byte</code></a>
	 */
	public static LuaFunction byteFn() {
		return BYTE;
	}

	/**
	 * Returns the function {@code string.char}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code string.char (···)}
	 *
	 * <p>Receives zero or more integers. Returns a string with length equal to the number
	 * of arguments, in which each character has the internal numeric code equal
	 * to its corresponding argument.</p>
	 *
	 * <p>Numeric codes are not necessarily portable across platforms.</p>
	 * </blockquote>
	 *
	 * @return  the {@code string.char} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-string.char">
	 *     the Lua 5.3 Reference Manual entry for <code>string.char</code></a>
	 */
	public static LuaFunction charFn() {
		return CHAR;
	}

	/**
	 * Returns the function {@code string.dump}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code string.dump (function [, strip])}
	 *
	 * <p>Returns a string containing a binary representation (a binary chunk) of the given
	 * function, so that a later {@link BasicLib.Load <code>load</code>} on this string
	 * returns a copy of the function (but with new upvalues). If {@code strip} is a true value,
	 * the binary representation may not include all debug information about the function,
	 * to save space.</p>
	 *
	 * <p>Functions with upvalues have only their number of upvalues saved. When (re)loaded,
	 * those upvalues receive fresh instances containing <b>nil</b>. (You can use the debug
	 * library to serialize and reload the upvalues of a function in a way adequate
	 * to your needs.)</p>
	 * </blockquote>
	 *
	 * @return  the {@code string.dump} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-string.dump">
	 *     the Lua 5.3 Reference Manual entry for <code>string.dump</code></a>
	 */
	public static LuaFunction dump() {
		return DUMP;
	}

	/**
	 * Returns the function {@code string.find}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code string.find (s, pattern [, init [, plain]])}
	 *
	 * <p>Looks for the first match of {@code pattern} (see §6.4.1) in the string {@code s}.
	 * If it finds a match, then find returns the indices of {@code s} where this occurrence
	 * starts and ends; otherwise, it returns <b>nil</b>. A third, optional numeric argument
	 * {@code init} specifies where to start the search; its default value is 1 and can
	 * be negative. A value of <b>true</b> as a fourth, optional argument {@code plain}
	 * turns off the pattern matching facilities, so the function does a plain "find substring"
	 * operation, with no characters in pattern being considered magic. Note that
	 * if {@code plain} is given, then {@code init} must be given as well.</p>
	 *
	 * <p>If the {@code pattern} has captures, then in a successful match the captured values
	 * are also returned, after the two indices.</p>
	 * </blockquote>
	 *
	 * @return  the {@code string.find} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-string.find">
	 *     the Lua 5.3 Reference Manual entry for <code>string.find</code></a>
	 */
	public static LuaFunction find() {
		return FIND;
	}

	/**
	 * Returns the function {@code string.format}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code string.format (formatstring, ···)}
	 *
	 * <p>Returns a formatted version of its variable number of arguments following
	 * the description given in its first argument (which must be a string). The format string
	 * follows the same rules as the ISO C function {@code sprintf}. The only differences
	 * are that the options/modifiers {@code *}, {@code h}, {@code L}, {@code l}, {@code n},
	 * and {@code p} are not supported and that there is an extra option, {@code q}.
	 * The {@code q} option formats a string between double quotes, using escape sequences
	 * when necessary to ensure that it can safely be read back by the Lua interpreter.
	 * For instance, the call</p>
	 *
	 * <pre>
	 * {@code
	 * string.format('%q', 'a string with "quotes" and \n new line')
	 * }
	 * </pre>
	 *
	 * <p>may produce the string:</p>
	 *
	 * <pre>
	 * {@code
	 * "a string with \"quotes\" and \
	 * new line"}
	 * }
	 * </pre>
	 *
	 * <p>Options {@code A}, {@code a}, {@code E}, {@code e}, {@code f}, {@code G}, and {@code g}
	 * all expect a number as argument. Options {@code c}, {@code d}, {@code i}, {@code o},
	 * {@code u}, {@code X}, and {@code x} expect an integer. Option {@code q} expects a string.
	 * Option {@code s} expects a string; if its argument is not a string, it is converted
	 * to one following the same rules of {@link BasicLib#tostring() <code>tostring</code>}.
	 * If the option has any modifier (flags, width, length), the string argument should
	 * not contain embedded zeros. When Lua is compiled with a non-C99 compiler, options
	 * {@code A} and {@code a} (hexadecimal floats) do not support any modifier (flags, width,
	 * length).</p>
	 * </blockquote>
	 *
	 * @return  the {@code string.format} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-string.format">
	 *     the Lua 5.3 Reference Manual entry for <code>string.format</code></a>
	 */
	public static LuaFunction format() {
		return FORMAT;
	}

	/**
	 * Returns the function {@code string.gmatch}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code string.gmatch (s, pattern)}
	 *
	 * <p>Returns an iterator function that, each time it is called, returns the next captures
	 * from {@code pattern} (see §6.4.1) over the string {@code s}. If {@code pattern} specifies
	 * no captures, then the whole match is produced in each call.</p>
	 *
	 * <p>As an example, the following loop will iterate over all the words from string {@code s},
	 * printing one per line:
	 *
	 * <pre>
	 * {@code
	 * s = "hello world from Lua"
	 * for w in string.gmatch(s, "%a+") do
	 *   print(w)
	 * end
	 * }
	 * </pre>
	 *
	 * <p>The next example collects all pairs {@code key=value} from the given string into
	 * a table:</p>
	 *
	 * <pre>
	 * {@code
	 * t = {}
	 * s = "from=world, to=Lua"
	 * for k, v in string.gmatch(s, "(%w+)=(%w+)") do
	 *   t[k] = v
	 * end
	 * }
	 * </pre>
	 *
	 * <p>For this function, a caret '{@code ^}' at the start of a pattern does not work as
	 * an anchor, as this would prevent the iteration.</p>
	 * </blockquote>
	 *
	 * @return  the {@code string.gmatch} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-string.gmatch">
	 *     the Lua 5.3 Reference Manual entry for <code>string.gmatch</code></a>
	 */
	public static LuaFunction gmatch() {
		return GMATCH;
	}

	/**
	 * Returns the function {@code string.gsub}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code string.gsub (s, pattern, repl [, n])}
	 *
	 * <p>Returns a copy of {@code s} in which all (or the first {@code n}, if given) occurrences
	 * of the pattern (see §6.4.1) have been replaced by a replacement string specified
	 * by {@code repl}, which can be a string, a table, or a function. {@code gsub} also returns,
	 * as its second value, the total number of matches that occurred. The name {@code gsub} comes
	 * from <i>Global SUBstitution</i>.</p>
	 *
	 * <p>If {@code repl} is a string, then its value is used for replacement.
	 * The character {@code %} works as an escape character: any sequence in {@code repl}
	 * of the form {@code %d}, with {@code d} between 1 and 9, stands for the value of
	 * the {@code d}-th captured substring. The sequence {@code %0} stands for the whole match.
	 * The sequence {@code %%} stands for a single {@code %}.</p>
	 *
	 * <p>If {@code repl} is a table, then the table is queried for every match, using the first
	 * capture as the key.</p>
	 *
	 * <p>If {@code repl} is a function, then this function is called every time a match occurs,
	 * with all captured substrings passed as arguments, in order.</p>
	 *
	 * <p>In any case, if the pattern specifies no captures, then it behaves as if the whole
	 * pattern was inside a capture.</p>
	 *
	 * <p>If the value returned by the table query or by the function call is a string
	 * or a number, then it is used as the replacement string; otherwise, if it is <b>false</b>
	 * or <b>nil</b>, then there is no replacement (that is, the original match is kept
	 * in the string).</p>
	 *
	 * <p>Here are some examples:</p>
	 *
	 * <pre>
	 * {@code
	 * x = string.gsub("hello world", "(%w+)", "%1 %1")
	 * --> x="hello hello world world"
	 * }
	 * </pre>
	 *
	 * <pre>
	 * {@code
	 * x = string.gsub("hello world", "%w+", "%0 %0", 1)
	 * --> x="hello hello world"
	 * }
	 * </pre>
	 *
	 * <pre>
	 * {@code
	 * x = string.gsub("hello world from Lua", "(%w+)%s*(%w+)", "%2 %1")
	 * --> x="world hello Lua from"
	 * }
	 * </pre>
	 *
	 * <pre>
	 * {@code
	 * x = string.gsub("home = $HOME, user = $USER", "%$(%w+)", os.getenv)
	 * --> x="home = /home/roberto, user = roberto"
	 * }
	 * </pre>
	 *
	 * <pre>
	 * {@code
	 * x = string.gsub("4+5 = $return 4+5$", "%$(.-)%$", function (s)
	 *       return load(s)()
	 *     end)
	 * --> x="4+5 = 9"
	 * }
	 * </pre>
	 *
	 * <pre>
	 * {@code
	 * local t = {name="lua", version="5.3"}
	 * x = string.gsub("$name-$version.tar.gz", "%$(%w+)", t)
	 * --> x="lua-5.3.tar.gz"
	 * }
	 * </pre>
	 * </blockquote>
	 *
	 * @return  the {@code string.gsub} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-string.gsub">
	 *     the Lua 5.3 Reference Manual entry for <code>string.gsub</code></a>
	 */
	public static LuaFunction gsub() {
		return GSUB;
	}

	/**
	 * Returns the function {@code string.len}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code string.len (s)}
	 *
	 * <p>Receives a string and returns its length. The empty string {@code ""} has length 0.
	 * Embedded zeros are counted, so {@code "a\000bc\000"} has length 5.</p>
	 * </blockquote>
	 *
	 * @return  the {@code string.len} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-string.len">
	 *     the Lua 5.3 Reference Manual entry for <code>string.len</code></a>
	 */
	public static LuaFunction len() {
		return LEN;
	}

	/**
	 * Returns the function {@code string.lower}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code string.lower (s)}
	 *
	 * <p>Receives a string and returns a copy of this string with all uppercase letters changed
	 * to lowercase. All other characters are left unchanged. The definition of what an uppercase
	 * letter is depends on the current locale.</p>
	 * </blockquote>
	 *
	 * @return  the {@code string.lower} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-string.lower">
	 *     the Lua 5.3 Reference Manual entry for <code>string.lower</code></a>
	 */
	public static LuaFunction lower() {
		return LOWER;
	}

	/**
	 * Returns the function {@code string.match}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code string.match (s, pattern [, init])}
	 *
	 * <p>Looks for the first match of {@code pattern} (see §6.4.1) in the string {@code s}.
	 * If it finds one, then {@code match} returns the captures from the pattern; otherwise
	 * it returns <b>nil</b>. If {@code pattern} specifies no captures, then the whole match
	 * is returned. A third, optional numeric argument {@code init} specifies where to start
	 * the search; its default value is 1 and can be negative.</p>
	 * </blockquote>
	 *
	 * @return  the {@code string.match} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-string.match">
	 *     the Lua 5.3 Reference Manual entry for <code>string.match</code></a>
	 */
	public static LuaFunction match() {
		return MATCH;
	}

	/**
	 * Returns the function {@code string.pack}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code string.pack (fmt, v1, v2, ···)}
	 *
	 * <p>Returns a binary string containing the values {@code v1}, {@code v2}, etc. packed
	 * (that is, serialized in binary form) according to the format string {@code fmt}
	 * (see §6.4.2).</p>
	 * </blockquote>
	 *
	 * @return  the {@code string.pack} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-string.pack">
	 *     the Lua 5.3 Reference Manual entry for <code>string.pack</code></a>
	 */
	public static LuaFunction pack() {
		return PACK;
	}

	/**
	 * Returns the function {@code string.packsize}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code string.packsize (fmt)}
	 *
	 * <p>Returns the size of a string resulting from {@link #pack() <code>string.pack</code>}
	 * with the given format. The format string cannot have the variable-length options
	 * '{@code s}' or '{@code z}' (see §6.4.2).</p>
	 * </blockquote>
	 *
	 * @return  the {@code string.packsize} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-string.packsize">
	 *     the Lua 5.3 Reference Manual entry for <code>string.packsize</code></a>
	 */
	public static LuaFunction packsize() {
		return PACKSIZE;
	}

	/**
	 * Returns the function {@code string.rep}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code string.rep (s, n [, sep])}
	 *
	 * <p>Returns a string that is the concatenation of {@code n} copies of the string {@code s}
	 * separated by the string {@code sep}. The default value for {@code sep} is the empty string
	 * (that is, no separator). Returns the empty string if {@code n} is not positive.</p>
	 *
	 * <p>(Note that it is very easy to exhaust the memory of your machine with a single call
	 * to this function.)</p>
	 * </blockquote>
	 *
	 * @return  the {@code string.rep} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-string.rep">
	 *     the Lua 5.3 Reference Manual entry for <code>string.rep</code></a>
	 */
	public static LuaFunction rep() {
		return REP;
	}

	/**
	 * Returns the function {@code string.reverse}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code string.reverse (s)}
	 *
	 * <p>Returns a string that is the string {@code s} reversed.</p>
	 * </blockquote>
	 *
	 * @return  the {@code string.reverse} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-string.reverse">
	 *     the Lua 5.3 Reference Manual entry for <code>string.reverse</code></a>
	 */
	public static LuaFunction reverse() {
		return REVERSE;
	}

	/**
	 * Returns the function {@code string.sub}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code string.sub (s, i [, j])}
	 *
	 * <p>Returns the substring of {@code s} that starts at {@code i} and continues until
	 * {@code j}; {@code i} and {@code j} can be negative. If {@code j} is absent, then it
	 * is assumed to be equal to -1 (which is the same as the string length). In particular,
	 * the call {@code string.sub(s,1,j)} returns a prefix of {@code s} with length {@code j},
	 * and {@code string.sub(s, -i)} returns a suffix of {@code s} with length {@code i}.</p>
	 *
	 * <p>If, after the translation of negative indices, {@code i} is less than 1,
	 * it is corrected to 1. If {@code j} is greater than the string length, it is corrected
	 * to that length. If, after these corrections, {@code i} is greater than {@code j},
	 * the function returns the empty string.</p>
	 * </blockquote>
	 *
	 * @return  the {@code string.sub} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-string.sub">
	 *     the Lua 5.3 Reference Manual entry for <code>string.sub</code></a>
	 */
	public static LuaFunction sub() {
		return SUB;
	}

	/**
	 * Returns the function {@code string.unpack}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code string.unpack (fmt, s [, pos])}
	 *
	 * <p>Returns the values packed in string {@code s} (see
	 * {@link #pack() <code>string.pack</code>}) according to the format string {@code fmt}
	 * (see §6.4.2). An optional {@code pos} marks where to start reading in {@code s}
	 * (default is 1). After the read values, this function also returns the index of the first
	 * unread byte in {@code s}.</p>
	 * </blockquote>
	 *
	 * @return  the {@code string.unpack} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-string.unpack">
	 *     the Lua 5.3 Reference Manual entry for <code>string.unpack</code></a>
	 */
	public static LuaFunction unpack() {
		return UNPACK;
	}

	/**
	 * Returns the function {@code string.upper}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code string.upper (s)}
	 *
	 * <p>Receives a string and returns a copy of this string with all lowercase letters changed
	 * to uppercase. All other characters are left unchanged. The definition of what a lowercase
	 * letter is depends on the current locale.</p>
	 * </blockquote>
	 *
	 * @return  the {@code string.upper} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-string.upper">
	 *     the Lua 5.3 Reference Manual entry for <code>string.upper</code></a>
	 */
	public static LuaFunction upper() {
		return UPPER;
	}


	private StringLib() {
		// not to be instantiated
	}

	/**
	 * Installs the string library to the global environment {@code env} in the state
	 * context {@code context}.
	 *
	 * <p>If {@code env.package.loaded} is a table, adds the library table
	 * to it with the key {@code "string"}, using raw access.</p>
	 *
	 * @param context  the state context, must not be {@code null}
	 * @param env  the global environment, must not be {@code null}
	 *
	 * @throws NullPointerException  if {@code context} or {@code env} is {@code null}
	 */
	public static void installInto(StateContext context, Table env) {
		Objects.requireNonNull(context);
		Objects.requireNonNull(env);

		Table t = context.newTable();

		t.rawset("byte", byteFn());
		t.rawset("char", charFn());
		t.rawset("dump", dump());
		t.rawset("find", find());
		t.rawset("format", format());
		t.rawset("gmatch", gmatch());
		t.rawset("gsub", gsub());
		t.rawset("len", len());
		t.rawset("lower", lower());
		t.rawset("match", match());
		t.rawset("pack", pack());
		t.rawset("packsize", packsize());
		t.rawset("rep", rep());
		t.rawset("reverse", reverse());
		t.rawset("sub", sub());
		t.rawset("unpack", unpack());
		t.rawset("upper", upper());

		// set metatable for the string type
		Table mt = context.newTable();
		mt.rawset(Metatables.MT_INDEX, t);
		context.setStringMetatable(mt);

		ModuleLib.install(env, "string", t);
	}

	// positions are Lua integers; lowerBound keeps a start beyond the end of the string as it is
	private static long lowerBound(long i, int len) {
		long j = i < 0 ? len + i + 1 : i;
		return Math.max(1, j);
	}

	private static int upperBound(long i, int len) {
		long j = i < 0 ? len + i + 1 : i;
		return (int) Math.max(0, Math.min(len, j));
	}

	// StringPattern works on raw strings, with one char for each byte. Captures are raw strings
	// or positions, and this makes them what a Lua program gets to see. As in Lua, an unfinished
	// capture (null) is an error once its value is used.
	private static Object toLuaValue(Object capture) {
		if (capture == null) {
			throw new LuaRuntimeException("unfinished capture");
		}
		return capture instanceof String ? ByteString.fromRaw((String) capture) : capture;
	}

	private static List<Object> toLuaValues(List<Object> captures) {
		List<Object> result = new ArrayList<>(captures.size());
		for (Object capture : captures) {
			result.add(toLuaValue(capture));
		}
		return result;
	}

	// Charges, before it is done, the work of a pattern function that its steps don't count:
	// making raw strings of its arguments (rawBytes bytes) and parsing the pattern.
	private static void chargePreparation(ExecutionContext context, long rawBytes, ByteString pattern) {
		WorkMeter.charge(context, rawBytes * WorkMeter.CONVERT_BYTE
				+ (long) pattern.lengthEstimate() * WorkMeter.PATTERN_CHAR);
	}

	// Charges, before it is done, converting a string of this length byte by byte.
	private static void chargeConversion(ExecutionContext context, long length) {
		WorkMeter.charge(context, length * WorkMeter.CONVERT_BYTE);
	}

	/** The most values that string.byte returns, as table.unpack. */
	static final int MAX_BYTE_VALUES = 1000000;

	/** The most values that string.unpack returns, its position included, as string.byte. */
	static final int MAX_UNPACK_VALUES = MAX_BYTE_VALUES;

	private static byte toLower(byte b) {
		int c = b & 0xff;
		// FIXME: dealing with ASCII only
		return c >= 'A' && c <= 'Z' ? (byte) (c - (int) 'A' + (int) 'a') : b;
	}

	private static ByteString toLowerCase(ExecutionContext context, ByteString s) {
		chargeConversion(context, s.lengthEstimate());

		byte[] bytes = s.getBytes();
		boolean changed = false;
		for (int i = 0; i < bytes.length; i++) {
			byte b = bytes[i];
			byte c = toLower(b);
			if (b != c) {
				bytes[i] = c;
				changed = true;
			}
		}

		return changed ? ByteString.copyOf(bytes) : s;
	}

	private static byte toUpper(byte b) {
		int c = b & 0xff;
		// FIXME: dealing with ASCII only
		return c >= 'a' && c <= 'z' ? (byte) (c - (int) 'a' + (int) 'A') : b;
	}

	private static ByteString toUpperCase(ExecutionContext context, ByteString s) {
		chargeConversion(context, s.lengthEstimate());

		byte[] bytes = s.getBytes();
		boolean changed = false;
		for (int i = 0; i < bytes.length; i++) {
			byte b = bytes[i];
			byte c = toUpper(b);
			if (b != c) {
				bytes[i] = c;
				changed = true;
			}
		}

		return changed ? ByteString.copyOf(bytes) : s;
	}

	static class Byte extends AbstractLibFunction {

		@Override
		protected String name() {
			return "byte";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			ByteString s = args.nextString();
			long i = args.nextOptionalInteger(1);
			long j = args.nextOptionalInteger(i);

			int len = s.length();

			i = lowerBound(i, len);
			j = upperBound(j, len);

			if (i > j) {
				context.getReturnBuffer().setTo();
				return;
			}
			if (j - i >= MAX_BYTE_VALUES) {
				throw new LuaRuntimeException("stack overflow (string slice too long)");
			}
			int n = (int) (j - i + 1);
			WorkMeter.charge(context, (long) n * WorkMeter.VALUE);

			Object[] values = new Object[n];
			for (int k = 0; k < n; k++) {
				values[k] = Long.valueOf(s.byteAt((int) i - 1 + k) & 0xff);
			}
			context.getReturnBuffer().setToContentsOf(values);
		}

	}

	static class Char extends AbstractLibFunction {

		@Override
		protected String name() {
			return "char";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			byte[] bytes = new byte[args.size()];
			WorkMeter.charge(context, (long) bytes.length * WorkMeter.NUMBER_ARGUMENT);

			for (int i = 0; i < bytes.length; i++) {
				bytes[i] = (byte) args.nextIntRange(0, 255);
			}

			ByteString s = ByteString.copyOf(bytes);
			context.getReturnBuffer().setTo(s);
		}

	}

	static class Dump extends AbstractLibFunction {

		@Override
		protected String name() {
			return "dump";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			LuaFunction f = args.nextFunction();
			boolean strip = args.hasNext() && args.nextBoolean();

			throw new IllegalOperationAttemptException("unable to dump given function");
		}

	}

	static class Find extends AbstractLibFunction {

		@Override
		protected String name() {
			return "find";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			ByteString str = args.nextString();
			ByteString patternStr = args.nextString();
			long init = args.nextOptionalInteger(1);
			boolean plain = args.nextOptionalBoolean(false);

			init = lowerBound(init, str.length());
			if (init > str.length() + 1) {
				// the search starts after the end of the string: nothing can be found
				context.getReturnBuffer().setTo(null);
				return;
			}

			if (plain || noSpecials(patternStr)) {
				// find a substring (as in PUC-Lua also when the pattern has no special characters)
				int at = indexOf(str, patternStr, (int) init - 1, WorkMeter.forBytes(context));
				if (at >= 0) {
					context.getReturnBuffer().setTo(
							(long) (at + 1),
							(long) (at + patternStr.length()));
				}
				else {
					context.getReturnBuffer().setTo(null);
				}
			}
			else {
				// find a pattern
				chargePreparation(context, (long) str.lengthEstimate() + patternStr.lengthEstimate(), patternStr);
				String s = str.toRawString();
				String pattern = patternStr.toRawString();

				StringPattern pat = StringPattern.fromString(pattern);

				StringPattern.Match m = pat.match(s, (int) init - 1, context);

				if (m != null) {
					List<Object> result = new ArrayList<>();
					result.add((long) (m.beginIndex() + 1));
					result.add((long) m.endIndex());
					result.addAll(toLuaValues(m.captures()));
					context.getReturnBuffer().setToContentsOf(result);
				}
				else {
					// no match
					context.getReturnBuffer().setTo(null);
				}
			}
		}

		/** PUC-Lua's {@code SPECIALS}: a pattern without these characters is searched as plain text. */
		private static final String SPECIALS = "^$*+?.([%-";

		/** Whether {@code pattern} has none of the {@link #SPECIALS}, as PUC-Lua's {@code nospecials}. */
		static boolean noSpecials(ByteString pattern) {
			for (int i = 0; i < pattern.length(); i++) {
				if (SPECIALS.indexOf((char) (pattern.byteAt(i) & 0xff)) >= 0) {
					return false;
				}
			}
			return true;
		}

		/**
		 * The index of the first occurrence of {@code p} in {@code s} at or after {@code from},
		 * or {@code -1}, as {@link String#indexOf(String, int)}. The meter counts the bytes
		 * compared: at most the length of {@code p} at each position.
		 */
		static int indexOf(ByteString s, ByteString p, int from, WorkMeter meter) {
			// copied once: much faster than byteAt at every position
			byte[] a = s.getBytes();
			byte[] b = p.getBytes();
			meter.add(((long) a.length + b.length) * WorkMeter.BYTE);

			int n = a.length;
			int m = b.length;
			from = Math.max(from, 0);
			if (from >= n) {
				return m == 0 ? n : -1;
			}
			if (m == 0) {
				return from;
			}

			byte first = b[0];
			int last = n - m;
			int i = from;
			while (i <= last) {
				// the positions are counted in pieces, the bytes compared after each try
				int end = Math.min(last, i + 4095);
				meter.add((long) (end - i + 1) * WorkMeter.COMPARE_BYTE);
				for ( ; i <= end; i++) {
					if (a[i] == first) {
						int k = 1;
						while (k < m && a[i + k] == b[k]) {
							k++;
						}
						if (k > 1) {
							meter.add((long) k * WorkMeter.COMPARE_BYTE);
						}
						if (k == m) {
							return i;
						}
					}
				}
			}
			return -1;
		}

	}

	static class Format extends AbstractLibFunction {

		@Override
		protected String name() {
			return "format";
		}

		private static class SuspendedState {

			public final String fmt;  // the format string
			public final String str;  // the string so far
			public final ArgumentIterator args;
			public final int index;

			// flags for the suspended %s
			public final int width;
			public final int flags;
			public final int precision;

			public SuspendedState(String fmt, String str, ArgumentIterator args, int index, int width, int flags, int precision) {
				this.fmt = fmt;
				this.str = str;
				this.args = args;
				this.index = index;
				this.width = width;
				this.flags = flags;
				this.precision = precision;
			}

		}

		// as lua_pushfstring's %c: a printable ASCII character as it is, any other byte as its code
		private static String optionToString(char c) {
			if (c >= 0x20 && c <= 0x7e) {
				return "%" + c;
			}
			else {
				return "%<\\" + ((int) c) + ">";
			}
		}

		private static void repeatChar(char c, int num, StringBuilder bld) {
			for (int i = 0; i < num; i++) {
				bld.append(c);
			}
		}

		private static String padLeft(String s, char c, int width) {
			int diff = width - s.length();

			if (diff > 0) {
				StringBuilder bld = new StringBuilder();
				repeatChar(c, diff, bld);
				bld.append(s);
				return bld.toString();
			}
			else {
				return s;
			}
		}

		private static String padRight(String s, char c, int width) {
			int diff = width - s.length();

			if (diff > 0) {
				StringBuilder bld = new StringBuilder();
				bld.append(s);
				repeatChar(c, diff, bld);
				return bld.toString();
			}
			else {
				return s;
			}
		}

		private static final long L_1E18  = 1000000000000000000L;
		private static final long L_9E18  =  9 * L_1E18;
		private static final long L_10E18 = 10 * L_1E18;  // overflows, and that's the point

		public static String longToUnsignedString(long x) {

			// Maximum value representable by signed long is    (2^63 - 1)
			//                             by unsigned long is  (2^64 - 1)
			//
			// Now,
			//        9e18 < (2^63 - 1) < 10e18 < (2^64 - 1) < 20e18
			//
			// If signed(x) >= 0, then signed(x) == unsigned(x).
			// If signed(x) < 0, then unsigned(x) >= 2^63, and therefore unsigned(x) > unsigned(9e18).
			// Now we only need to check whether unsigned(x) >= unsigned(10e18) -- if so,
			// the leftmost digit is necessarily '1' (since 20e18 > 2^64), followed by 19 digits;
			// otherwise, the leftmost digit is '9', followed by 18 digits.
			// In 2's complement, for a, b such that both unsigned(a) >= 2^63 and unsigned(b) >= 2^63,
			// (signed(a) < signed(b)) iff (unsigned(a) < unsigned(b)),
			// so the test is equivalent to signed(x) >= signed(10e18).

			return x >= 0
					? Long.toString(x)
					: (x >= L_10E18
							? '1' + padLeft(Long.toString(x - L_10E18), '0', 19)
							: '9' + padLeft(Long.toString(x - L_9E18), '0', 18));
		}

		private int literal(String fmt, int from, StringBuilder bld) {
			int index = from;
			while (index < fmt.length()) {
				char c = fmt.charAt(index++);

				if (c != '%') {
					bld.append(c);
				}
				else {
					if (index < fmt.length() && fmt.charAt(index) == '%') {
						// literal '%'
						bld.append('%');
						index += 1;
					}
					else {
						return index;
					}
				}

			}
			return -1;
		}

		private static IllegalArgumentException invalidOptionException(char c) {
			return new IllegalArgumentException("invalid option '" + optionToString(c) + "' to 'format'");
		}

		private static boolean hasFlag(int flags, int mask) {
			return (flags & mask) != 0;
		}

		private static String sign(boolean nonNegative, int flags) {
			return nonNegative
					? (hasFlag(flags, FLAG_SIGN_ALWAYS)
							? "+"
							: (hasFlag(flags, FLAG_SIGN_SPACE)
									? " "
									: ""))
					: "-";
		}

		private static String altForm(long value, int flags, String prefix) {
			return value != 0 && hasFlag(flags, FLAG_ALT_FORM) ? prefix : "";
		}

		private static String padded(int precision, String digits) {
			return precision >= 0
					? padLeft("0".equals(digits) ? "" : digits, '0', precision)
					: digits;
		}

		private static String trimmed(int precision, String chars) {
			return precision >= 0
					? chars.substring(0, Math.min(chars.length(), precision))
					: chars;
		}

		private static String justified(int width, int flags, String digits) {
			return width >= 0
					? (hasFlag(flags, FLAG_LEFTJUSTIFY)
							? padRight(digits, ' ', width)
							: padLeft(digits, ' ', width))
					: digits;
		}

		/**
		 * An integer conversion, justified to the width as C's printf does: with the flag {@code 0}
		 * the digits are padded with zeros after the sign or prefix, unless the flag {@code -} or a
		 * precision is given; otherwise the whole is padded with spaces.
		 */
		private static String justifiedInteger(int width, int flags, int precision, String prefix, String digits) {
			if (width >= 0 && precision < 0
					&& hasFlag(flags, FLAG_ZERO_PAD) && !hasFlag(flags, FLAG_LEFTJUSTIFY)) {
				return prefix + padLeft(digits, '0', width - prefix.length());
			}
			return justified(width, flags, prefix + digits);
		}

		private static final int FLAG_LEFTJUSTIFY = 1 << 1;
		private static final int FLAG_SIGN_ALWAYS = 1 << 2;
		private static final int FLAG_SIGN_SPACE = 1 << 3;
		private static final int FLAG_ZERO_PAD = 1 << 4;
		private static final int FLAG_ALT_FORM = 1 << 5;

		// the number of different flags (PUC-Lua's L_FMTFLAGS)
		private static final int MAX_FLAGS = 5;

		private static void format_signed_integer(StringBuilder bld, ArgumentIterator args, char spec, int width, int flags, int precision) {
			long l = args.nextInteger();

			String ls = LuaFormat.toString(l);
			String digits = l < 0 ? ls.substring(1) : ls;  // ignore the sign, we'll re-attach it later
			bld.append(justifiedInteger(width, flags, precision,
					sign(l >= 0, flags), padded(precision, digits)));
		}

		private static void format_unsigned_integer(StringBuilder bld, ArgumentIterator args, int width, int flags, int precision) {
			long l = args.nextInteger();

			String digits = longToUnsignedString(l);
			bld.append(justifiedInteger(width, flags, precision, "", padded(precision, digits)));
		}

		private static void format_octal_integer(StringBuilder bld, ArgumentIterator args, int width, int flags, int precision) {
			long l = args.nextInteger();

			String digits = padded(precision, Long.toOctalString(l));
			if (hasFlag(flags, FLAG_ALT_FORM) && !digits.startsWith("0")) {
				// as C: '#' raises the precision just enough to make the first digit a zero
				digits = "0" + digits;
			}
			bld.append(justifiedInteger(width, flags, precision, "", digits));
		}

		private static void format_hex_integer(StringBuilder bld, ArgumentIterator args, boolean uppercase, int width, int flags, int precision) {
			long l = args.nextInteger();

			String digits = Long.toHexString(l);
			String lowerCaseResult = justifiedInteger(width, flags, precision,
					altForm(l, flags, "0x"), padded(precision, digits));

			bld.append(uppercase ? lowerCaseResult.toUpperCase() : lowerCaseResult);
		}

		private static void format_char(StringBuilder bld, ArgumentIterator args, int width, int flags) {
			bld.append(justified(width, flags, Character.toString((char) args.nextInteger())));
		}

		private static void format_float(StringBuilder bld, ArgumentIterator args, char spec, int width, int flags, int precision) {
			double v = args.nextFloat();

			if (Double.isNaN(v) || Double.isInfinite(v)) {
				// as C's printf on Linux: also a NaN has a sign, its sign bit
				String chars = sign(Double.doubleToRawLongBits(v) >= 0, flags)
						+ (Double.isNaN(v) ? LuaFormat.NAN : LuaFormat.INF);
				if (Character.isUpperCase(spec)) {
					chars = chars.toUpperCase(Locale.ROOT);
				}
				bld.append(justified(width, flags, chars));
			}
			else if (spec == 'a' || spec == 'A') {
				// Not with java.util.Formatter: its %a differs from C's (e.g. "0x1.0p0" for 1.0, no
				// precision 0, normalized subnormals).
				String prefix = sign(Double.doubleToRawLongBits(v) >= 0, flags) + "0x";
				String digits = hexFloat(Math.abs(v), precision, hasFlag(flags, FLAG_ALT_FORM));
				if (spec == 'A') {
					prefix = prefix.toUpperCase(Locale.ROOT);
					digits = digits.toUpperCase(Locale.ROOT);
				}
				if (hasFlag(flags, FLAG_ZERO_PAD) && !hasFlag(flags, FLAG_LEFTJUSTIFY)) {
					bld.append(prefix).append(padLeft(digits, '0', width - prefix.length()));
				}
				else {
					bld.append(justified(width, flags, prefix + digits));
				}
			}
			else {
				// Not with java.util.Formatter: it uses the default locale's decimal separator, rounds
				// the shortest decimal representation half up rather than the exact value, and its %g
				// keeps trailing zeros. Lua uses C's printf.
				boolean negative = v < 0 || (v == 0 && 1 / v < 0);
				String digits = LuaFormat.formatDecimal(Math.abs(v), Character.toLowerCase(spec), precision,
						hasFlag(flags, FLAG_ALT_FORM));
				if (Character.isUpperCase(spec)) {
					digits = digits.toUpperCase(Locale.ROOT);
				}
				String sign = negative ? "-"
						: hasFlag(flags, FLAG_SIGN_ALWAYS) ? "+"
						: hasFlag(flags, FLAG_SIGN_SPACE) ? " "
						: "";
				if (hasFlag(flags, FLAG_ZERO_PAD) && !hasFlag(flags, FLAG_LEFTJUSTIFY)) {
					bld.append(sign).append(padLeft(digits, '0', width - sign.length()));
				}
				else {
					bld.append(justified(width, flags, sign + digits));
				}
			}
		}

		/**
		 * A finite non-negative number as C's {@code printf} writes it for {@code %a} after the
		 * {@code "0x"} (as glibc does): a leading digit {@code 1}, or {@code 0} for zero and a
		 * subnormal number, the hexadecimal digits of the fraction (without trailing zeros if
		 * {@code precision} is negative, else rounded to the nearest, ties to even, to that many
		 * digits) and the binary exponent.
		 */
		static String hexFloat(double d, int precision, boolean altForm) {
			long bits = Double.doubleToRawLongBits(d);
			int exponent = (int) ((bits >>> 52) & 0x7ff);
			long fraction = bits & 0xfffffffffffffL;
			long lead = exponent != 0 ? 1 : 0;
			int e = exponent != 0 ? exponent - 1023 : (fraction != 0 ? -1022 : 0);

			String digits;
			if (precision < 0) {
				digits = String.format(Locale.ROOT, "%013x", fraction).replaceFirst("0+$", "");
			}
			else if (precision < 13) {
				int shift = (13 - precision) * 4;
				long kept = fraction >>> shift;
				long rest = fraction & ((1L << shift) - 1);
				long half = 1L << (shift - 1);
				long last = precision > 0 ? kept : lead;
				if (rest > half || (rest == half && (last & 1) != 0)) {
					kept++;
					if (kept == 1L << (precision * 4)) {
						// as C: "0x2p+0", not normalized
						kept = 0;
						lead++;
					}
				}
				digits = precision > 0 ? String.format(Locale.ROOT, "%0" + precision + "x", kept) : "";
			}
			else {
				digits = padRight(String.format(Locale.ROOT, "%013x", fraction), '0', precision);
			}

			return lead + (digits.isEmpty() && !altForm ? "" : ".") + digits
					+ "p" + (e < 0 ? "-" : "+") + Math.abs(e);
		}

		private void format_s(ExecutionContext context, WorkMeter work, String fmt, StringBuilder bld, ArgumentIterator args, int index, int width, int flags, int precision)
				throws ResolvedControlThrowable {
			Object v = args.nextAny();
			final String s;

			// as in Lua, __tostring comes first, also for a string or a number
			Object metamethod = Metatables.getMetamethod(context, BasicLib.MT_TOSTRING, v);
			if (metamethod != null) {
				// call __tostring
				try {
					Dispatch.call(context, metamethod, v);
				}
				catch (UnresolvedControlThrowable ct) {
					throw ct.resolve(this, new SuspendedState(fmt, bld.toString(), args, index, width, flags, precision));
				}
				resume_s(context, work, bld, args.position(), width, flags, precision);
				return;
			}
			else {
				ByteString stringValue = Conversions.stringValueOf(v);
				if (stringValue != null) {
					// made raw and appended, whatever the precision
					work.add(2L * stringValue.lengthEstimate() * WorkMeter.CONVERT_BYTE);
					s = stringValue.toRawString();
				}
				else {
					s = BasicLib.ToString.toStringWithName(context, v).toRawString();
				}
			}
			append_s(bld, args.position(), s, width, flags, precision);
		}

		private void resume_s(ExecutionContext context, WorkMeter work, StringBuilder bld, int arg, int width,
				int flags, int precision) {
			ByteString sv = BasicLib.ToString.resultOfToString(context.getReturnBuffer().get0());
			work.add(2L * sv.lengthEstimate() * WorkMeter.CONVERT_BYTE);
			append_s(bld, arg, sv.toRawString(), width, flags, precision);
		}

		/** As Lua: a string with a width, precision or flag must not contain zeros. */
		private void append_s(StringBuilder bld, int arg, String s, int width, int flags, int precision) {
			if ((width >= 0 || precision >= 0 || flags != 0) && s.indexOf('\0') >= 0) {
				throw new BadArgumentException(arg, name(), "string contains zeros");
			}
			bld.append(justified(width, flags, trimmed(precision, s)));
		}

		private void format_q(WorkMeter work, StringBuilder bld, ArgumentIterator args) {
			Object o = args.nextAny();
			final String s;

			if (o instanceof ByteString) {
				// escaped and appended
				work.add(2L * ((ByteString) o).lengthEstimate() * WorkMeter.CONVERT_BYTE);
			}

			if (o == null) s = LuaFormat.NIL.toString();
			else if (o instanceof Boolean) s = LuaFormat.toString(((Boolean) o).booleanValue());
			else if (o instanceof String) s = quoted(ByteString.of((String) o).toRawString());
			else if (o instanceof ByteString) s = quoted(((ByteString) o).toRawString());
			else if (o instanceof Number) s = literal(Conversions.toCanonicalNumber((Number) o));
			else {
				throw new BadArgumentException(args.position(), name(), "value has no literal form");
			}

			bld.append(s);
		}

		/**
		 * As Lua 5.3's {@code addquoted}: {@code raw} (a byte per character) in double quotes, with
		 * a backslash before {@code "}, {@code \} and a newline, a control character as a decimal
		 * escape ({@code \9}, or {@code \009} if a digit follows), and every other byte as it is.
		 */
		private static String quoted(String raw) {
			StringBuilder bld = new StringBuilder(raw.length() + 2);
			bld.append('"');
			for (int i = 0; i < raw.length(); i++) {
				char c = raw.charAt(i);
				if (c == '"' || c == '\\' || c == '\n') {
					bld.append('\\').append(c);
				}
				else if (c < 32 || c == 127) {
					// as C's iscntrl
					String code = Integer.toString(c);
					char next = i + 1 < raw.length() ? raw.charAt(i + 1) : 0;
					bld.append('\\');
					if (next >= '0' && next <= '9') {
						bld.append("000", code.length(), 3);
					}
					bld.append(code);
				}
				else {
					bld.append(c);
				}
			}
			return bld.append('"').toString();
		}

		/**
		 * As Lua 5.3's {@code addliteral} for a number: an integer in decimal (the minimum integer
		 * in hexadecimal, as no decimal literal reads back as it), a float as C's {@code %a}.
		 */
		private static String literal(Number n) {
			if (n instanceof Double) {
				double d = n.doubleValue();
				if (Double.isNaN(d) || Double.isInfinite(d)) {
					return LuaFormat.toString(d);
				}
				// C's %a from Java's: "0x1.0p0" is "0x1p+0"
				String s = Double.toHexString(d);
				int p = s.indexOf('p');
				String mantissa = s.substring(0, p);
				if (mantissa.endsWith(".0")) {
					mantissa = mantissa.substring(0, mantissa.length() - 2);
				}
				String exponent = s.substring(p + 1);
				return mantissa + "p" + (exponent.startsWith("-") ? exponent : "+" + exponent);
			}
			long l = n.longValue();
			return l == Long.MIN_VALUE ? "0x8000000000000000" : Long.toString(l);
		}

		private int placeholder(ExecutionContext context, WorkMeter work, String fmt, int from, StringBuilder bld, ArgumentIterator args)
				throws ResolvedControlThrowable {

			if (!args.hasNext()) {
				throw new BadArgumentException(args.size() + 1, name(), "no value");
			}

			int index = from;

			char c;

			int flags = 0;

			// flags: as in PUC-Lua, at most MAX_FLAGS flag characters, which may repeat
			{
				int numFlags = 0;
				boolean wasFlag = true;

				do {
					if (index < fmt.length()) {
						c = fmt.charAt(index++);
					}
					else {
						throw invalidOptionException('\0');
					}

					switch (c) {
						case '-': flags |= FLAG_LEFTJUSTIFY; break;
						case '+': flags |= FLAG_SIGN_ALWAYS; break;
						case ' ': flags |= FLAG_SIGN_SPACE; break;
						case '0': flags |= FLAG_ZERO_PAD; break;
						case '#': flags |= FLAG_ALT_FORM; break;

						default:
							// not a flag, take the character back
							index -= 1;
							wasFlag = false;
							break;
					}

					if (wasFlag && ++numFlags > MAX_FLAGS) {
						throw new IllegalArgumentException("invalid format (repeated flags)");
					}

				} while (wasFlag);
			}

			// width
			int width = -1;

			{
				boolean wasWidth = true;

				do {
					if (index < fmt.length()) {
						c = fmt.charAt(index++);
					}
					else {
						throw invalidOptionException('\0');
					}

					if (c >= '0' && c <= '9') {
						width = Math.max(0, width) * 10 + ((int) c - (int) '0');
						if (width >= 100) {
							throw new IllegalArgumentException("invalid format (width or precision too long)");
						}
					}
					else {
						// not a width specifier, put back
						index -= 1;
						wasWidth = false;
					}

				} while (wasWidth);
			}

			// precision
			int precision = -1;

			{
				if (index < fmt.length() && fmt.charAt(index) == '.') {
					index += 1;  // skip the '.'
					precision = 0;
					int start = index;

					boolean wasPrecision = true;
					do {
						if (index < fmt.length()) {
							c = fmt.charAt(index++);
						}
						else {
							throw invalidOptionException('\0');
						}

						if (c >= '0' && c <= '9') {
							precision = precision * 10 + ((int) c - (int) '0');
							// as in PUC-Lua, at most two digits, leading zeros included
							if (index - start > 2) {
								throw new IllegalArgumentException("invalid format (width or precision too long)");
							}
						}
						else {
							// not a width specifier, put back
							index -= 1;
							wasPrecision = false;
						}

					} while (wasPrecision);

				}
			}

			// type
			{
				char d = fmt.charAt(index++);

				switch (d) {

					case 'd':
					case 'i':
						format_signed_integer(bld, args, d, width, flags, precision);
						break;

					case 'u':
						format_unsigned_integer(bld, args, width, flags, precision);
						break;

					case 'o':
						format_octal_integer(bld, args, width, flags, precision);
						break;

					case 'x':
					case 'X':
						format_hex_integer(bld, args, d == 'X', width, flags, precision);
						break;

					case 'c':
						format_char(bld, args, width, flags);
						break;

					case 'f':
					case 'a':
					case 'A':
					case 'e':
					case 'E':
					case 'g':
					case 'G':
						format_float(bld, args, d, width, flags, precision);
						break;

					case 's':
						format_s(context, work, fmt, bld, args, index, width, flags, precision);
						break;

					case 'q':
						format_q(work, bld, args);
						break;

					default:
						throw new IllegalArgumentException("invalid option '" + optionToString(d) + "' to 'format'");

				}

			}

			return index < fmt.length() ? index : -1;
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			// raw strings, as for patterns: one char for each byte
			ByteString fmtString = args.nextString();
			// one meter for the whole call, which charges the work before it is done
			WorkMeter work = WorkMeter.forBytes(context);
			// made raw, and its literal parts appended
			work.add(2L * fmtString.lengthEstimate() * WorkMeter.CONVERT_BYTE);
			String fmt = fmtString.toRawString();
			StringBuilder bld = new StringBuilder();
			run(context, work, fmt, args, bld, 0);
		}

		@Override
		public void resume(ExecutionContext context, @Nullable Object suspendedState) throws ResolvedControlThrowable {
			SuspendedState ss = (SuspendedState) Objects.requireNonNull(suspendedState);

			StringBuilder bld = new StringBuilder(ss.str);

			// resume the suspended %s
			WorkMeter work = WorkMeter.forBytes(context);
			resume_s(context, work, bld, ss.args.position(), ss.width, ss.flags, ss.precision);

			// continue the loop
			run(context, work, ss.fmt, ss.args, bld, ss.index);
		}

		private void run(ExecutionContext context, WorkMeter work, String fmt, ArgumentIterator args, StringBuilder bld, int idx)
				throws ResolvedControlThrowable {
			do {
				idx = literal(fmt, idx, bld);
				if (idx >= 0) {
					idx = placeholder(context, work, fmt, idx, bld, args);
				}
			} while (idx >= 0);

			// the result is copied and made bytes
			work.add(2L * bld.length() * WorkMeter.CONVERT_BYTE);
			context.getReturnBuffer().setTo(ByteString.fromRaw(bld.toString()));
		}

	}

	static class GMatch extends AbstractLibFunction {

		static class IteratorFunction extends AbstractFunction0 {

			public final String string;
			public final StringPattern pattern;
			private final AtomicInteger index;
			private final AtomicInteger lastMatch;

			public IteratorFunction(String string, StringPattern pattern) {
				this.string = Objects.requireNonNull(string);
				this.pattern = Objects.requireNonNull(pattern);
				this.index = new AtomicInteger(0);
				this.lastMatch = new AtomicInteger(-1);
			}

			@Override
			public void invoke(ExecutionContext context) throws ResolvedControlThrowable {

				int idx = index.get();

				if (idx >= 0) {
					StringPattern.Match m = pattern.match(string, idx, context);
					if (m != null && m.endIndex() == lastMatch.get()) {
						// the empty string right after the last match is no match
						m = pattern.match(string, idx + 1, context);
					}

					if (m != null) {
						// found a match
						index.set(m.endIndex());
						lastMatch.set(m.endIndex());

						if (!m.captures().isEmpty()) {
							context.getReturnBuffer().setToContentsOf(toLuaValues(m.captures()));
						}
						else {
							context.getReturnBuffer().setTo(ByteString.fromRaw(m.fullMatch()));
						}
					}
					else {
						// no match; go to end state
						index.set(-1);
						context.getReturnBuffer().setTo();
					}
				}
				else {
					// in end state
					context.getReturnBuffer().setTo();
				}
			}

			@Override
			public void resume(ExecutionContext context, @Nullable Object suspendedState) throws ResolvedControlThrowable {
				throw new NonsuspendableFunctionException(this.getClass());
			}
		}

		@Override
		protected String name() {
			return "gmatch";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			ByteString str = args.nextString();
			ByteString patternStr = args.nextString();

			chargePreparation(context, (long) str.lengthEstimate() + patternStr.lengthEstimate(), patternStr);
			String s = str.toRawString();
			String pattern = patternStr.toRawString();

			StringPattern pat = StringPattern.fromString(pattern, true);

			LuaFunction f = new IteratorFunction(s, pat);

			context.getReturnBuffer().setTo(f);
		}

	}

	static class GSub extends AbstractLibFunction {

		private static final String ARG3_ERROR_MESSAGE = "string/function/table expected";

		@Override
		protected String name() {
			return "gsub";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			ByteString str = args.nextString();
			ByteString patternStr = args.nextString();
			long rawBytes = (long) str.lengthEstimate() + patternStr.lengthEstimate();

			final Object repl;
			if (!args.hasNext()) {
				throw new BadArgumentException(3, name(), ARG3_ERROR_MESSAGE);
			}
			else {
				Object o = args.nextAny();

				// a string?
				ByteString replStr = Conversions.stringValueOf(o);
				if (replStr != null) {
					rawBytes += replStr.lengthEstimate();
					repl = replStr;
				}
				else if (o instanceof Table || o instanceof LuaFunction) {
					repl = o;
				}
				else {
					throw new BadArgumentException(3, name(), ARG3_ERROR_MESSAGE);
				}
			}

			// a count beyond the number of matches (at most the length + 1) means all of them
			int n = (int) Math.max(0, Math.min(Integer.MAX_VALUE, args.nextOptionalInteger(Integer.MAX_VALUE)));

			chargePreparation(context, rawBytes, patternStr);
			String s = str.toRawString();
			String pattern = patternStr.toRawString();
			Object raw = repl instanceof ByteString ? ((ByteString) repl).toRawString() : repl;

			StringPattern pat = StringPattern.fromString(pattern);
			if (pat.isAnchored()) {
				// an anchored pattern matches at most once, at the start
				n = Math.min(n, 1);
			}

			run(context, s, 0, -1, new StringBuilder(), pat, 0, n, raw);
		}

		private static class State {

			public final String str;
			public final StringPattern pat;
			public final int count;
			public final int num;

			public final Object repl;

			public final StringBuilder bld;
			public final String fullMatch;
			public final int idx;

			private State(String str, StringPattern pat, int count, int num, Object repl, StringBuilder bld, String fullMatch, int idx) {
				this.str = str;
				this.pat = pat;
				this.count = count;
				this.num = num;
				this.repl = repl;
				this.bld = bld;
				this.fullMatch = fullMatch;
				this.idx = idx;
			}

		}

		// lastMatch: where the last replaced match ended, or -1
		private void run(ExecutionContext context, String str, int idx, int lastMatch, StringBuilder bld, StringPattern pat, int count, int num, Object repl)
				throws ResolvedControlThrowable {

			// charges the work of the matches and the result, so that the scheduler can stop a
			// call that takes too long
			WorkMeter work = WorkMeter.forPatternSteps(context);

			while (count < num) {
				StringPattern.Match m = pat.match(str, idx, work);

				if (m == null) {
					// no more matches
					break;
				}

				if (m.endIndex() == lastMatch) {
					// as in Lua 5.3, the empty string right after a match is no match: the character
					// after it goes into the result, and the search goes on after it
					if (idx < str.length()) {
						work.addAppend(1);
						bld.append(str.charAt(idx));
						idx += 1;
						continue;
					}
					else {
						break;
					}
				}

				count += 1;
				work.steps(WorkMeter.PATTERN_STEPS_PER_RESULT);

				// non-matching prefix
				if (idx < m.beginIndex()) {
					work.addAppend(m.beginIndex() - idx);
					bld.append(str.substring(idx, m.beginIndex()));
				}

				// as in Lua, only the captures that the replacement uses are converted
				List<Object> captures = m.captures().isEmpty()
						? Collections.singletonList((Object) m.fullMatch())
						: m.captures();

				idx = m.endIndex();
				lastMatch = idx;

				if (repl instanceof String) {
					// the replacement is scanned for its escapes at each match
					work.add((long) ((String) repl).length() * WorkMeter.CONVERT_BYTE);
					String r = stringReplace((String) repl, m.fullMatch(), captures);
					work.addAppend(r.length());
					bld.append(r);
				}
				else {
					// NOTE: throws and handles ControlThrowables
					nonStringReplace(
							context, str, pat, idx, count, num, bld,
							repl, m.fullMatch(), captures);
				}
			}

			// non-matching suffix
			if (idx < str.length()) {
				work.addAppend(str.length() - idx);
				bld.append(str.substring(idx, str.length()));
			}

			// the result is copied and made bytes
			work.add((long) bld.length() * WorkMeter.CONVERT_BYTE);
			context.getReturnBuffer().setTo(ByteString.fromRaw(bld.toString()), (long) count);
		}

		private static final String INVALID_ESCAPE = "invalid use of '%' in replacement string";

		private static String stringReplace(String s, String fullMatch, List<Object> captures) {
			StringBuilder bld = new StringBuilder();

			for (int i = 0; i < s.length(); i++) {
				char c = s.charAt(i);

				if (c == '%') {
					if (i + 1 >= s.length()) {
						throw new LuaRuntimeException(INVALID_ESCAPE);
					}
					char d = s.charAt(i + 1);
					i += 1;  // skip the escape

					if (d >= '0' && d <= '9') {
						int idx = (int) d - (int) '0';
						if (idx == 0) {
							bld.append(fullMatch);
						}
						else {
							if (idx - 1 < captures.size()) {
								// captures are either strings or integers
								ByteString sv = Conversions.stringValueOf(toLuaValue(captures.get(idx - 1)));
								assert (sv != null);
								bld.append(sv.toRawString());
							}
							else {
								throw new LuaRuntimeException("invalid capture index %" + idx);
							}
						}
					}
					else if (d == '%') {
						bld.append(d);
					}
					else {
						throw new LuaRuntimeException(INVALID_ESCAPE);
					}
				}
				else {
					bld.append(c);
				}
			}

			return bld.toString();
		}

		private void nonStringReplace(
				ExecutionContext context,
				String str,
				StringPattern pat,
				int idx,
				int count,
				int num,
				StringBuilder bld,
				Object repl,
				String fullMatch,
				List<Object> captures)
				throws ResolvedControlThrowable {

			assert (!captures.isEmpty());

			Object cap = captures.get(0);

			try {
				if (repl instanceof Table) {
					Dispatch.index(context, (Table) repl, toLuaValue(cap));
				}
				else if (repl instanceof LuaFunction) {
					Dispatch.call(context, (LuaFunction) repl, toLuaValues(captures).toArray());
				}
				else {
					throw new IllegalStateException("Illegal replacement: " + repl);
				}
			}
			catch (UnresolvedControlThrowable ct) {
				throw ct.resolve(this, new State(str, pat, count, num, repl, bld, fullMatch, idx));
			}
			resumeReplace(context, bld, fullMatch);
		}

		private static void resumeReplace(ExecutionContext context, StringBuilder bld, String fullMatch) {
			Object value = context.getReturnBuffer().get0();
			ByteString sv = Conversions.stringValueOf(value);
			if (sv != null) {
				bld.append(sv.toRawString());
			}
			else {
				if (!Conversions.booleanValueOf(value)) {
					// false or nil
	                bld.append(fullMatch);
				}
				else {
					throw new LuaRuntimeException("invalid replacement value (a "
							+ PlainValueTypeNamer.INSTANCE.typeNameOf(value) + ")");
				}
			}
		}


		@Override
		public void resume(ExecutionContext context, @Nullable Object suspendedState) throws ResolvedControlThrowable {
			State state = (State) Objects.requireNonNull(suspendedState);
			resumeReplace(context, state.bld, state.fullMatch);
			// the suspended call replaced the match that ended at idx
			run(context, state.str, state.idx, state.idx, state.bld, state.pat, state.count, state.num, state.repl);
		}

	}

	static class Len extends AbstractLibFunction {

		@Override
		protected String name() {
			return "len";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			ByteString s = args.nextString();
			context.getReturnBuffer().setTo((long) s.length());
		}

	}

	static class Lower extends AbstractLibFunction {

		@Override
		protected String name() {
			return "lower";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			ByteString s = args.nextString();
			context.getReturnBuffer().setTo(toLowerCase(context, s));
		}

	}

	static class Match extends AbstractLibFunction {

		@Override
		protected String name() {
			return "match";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			ByteString str = args.nextString();
			ByteString patternStr = args.nextString();
			long init = args.nextOptionalInteger(1);

			chargePreparation(context, (long) str.lengthEstimate() + patternStr.lengthEstimate(), patternStr);
			String s = str.toRawString();
			String pattern = patternStr.toRawString();
			init = lowerBound(init, s.length());
			if (init > s.length() + 1) {
				// the search starts after the end of the string: nothing can be found
				context.getReturnBuffer().setTo(null);
				return;
			}

			StringPattern pat = StringPattern.fromString(pattern);

			StringPattern.Match m = pat.match(s, (int) init - 1, context);
			if (m != null) {
				if (m.captures().isEmpty()) {
					context.getReturnBuffer().setTo(ByteString.fromRaw(m.fullMatch()));
				}
				else {
					context.getReturnBuffer().setToContentsOf(toLuaValues(m.captures()));
				}
			}
			else {
				// no match
				context.getReturnBuffer().setTo(null);
			}
		}

	}

	static class Pack extends AbstractLibFunction {

		@Override
		protected String name() {
			return "pack";
		}

		/** As Lua, whose {@code str_pack} puts a nil after its arguments: a missing value is nil. */
		private void requireValue(ArgumentIterator args, String expectedType) {
			if (!args.hasNext()) {
				throw new BadArgumentException(args.position() + 1, name(),
						expectedType + " expected, got nil");
			}
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			PackFormat format = new PackFormat(args.nextString(), name());
			ByteArrayOutputStream result = new ByteArrayOutputStream();
			// charges the bytes of each item before it is packed, so that the scheduler can stop a
			// call that would take too long before it allocates them
			WorkMeter bytes = WorkMeter.forBytes(context);
			long totalSize = 0;
			while (format.hasNext()) {
				format.next(totalSize);
				int size = format.size();
				totalSize = checkedSize(totalSize, format.toAlign() + (long) size);
				bytes.steps(format.toAlign());
				padding(result, format.toAlign());
				switch (Objects.requireNonNull(format.kind())) {
					case INT: {
						requireValue(args, "number");
						long n = args.nextInteger();
						if (size < PackFormat.INTEGER_SIZE) {
							long limit = 1L << (size * 8 - 1);
							if (n < -limit || n >= limit) {
								throw new BadArgumentException(args.position(), name(), "integer overflow");
							}
						}
						bytes.steps(size);
						packInteger(result, n, format.isLittleEndian(), size, n < 0);
						break;
					}
					case UINT: {
						requireValue(args, "number");
						long n = args.nextInteger();
						if (size < PackFormat.INTEGER_SIZE
								&& Long.compareUnsigned(n, 1L << (size * 8)) >= 0) {
							throw new BadArgumentException(args.position(), name(), "unsigned overflow");
						}
						bytes.steps(size);
						packInteger(result, n, format.isLittleEndian(), size, false);
						break;
					}
					case FLOAT: {
						requireValue(args, "number");
						double n = args.nextFloat();
						long bits = size == 4
								? Float.floatToRawIntBits((float) n)
								: Double.doubleToRawLongBits(n);
						bytes.steps(size);
						packInteger(result, bits, format.isLittleEndian(), size, false);
						break;
					}
					case CHAR: {
						requireValue(args, "string");
						ByteString s = args.nextString();
						if (s.length() > size) {
							throw new BadArgumentException(args.position(), name(),
									"string longer than given size");
						}
						bytes.steps(size);
						write(result, s);
						padding(result, size - s.length());
						break;
					}
					case STRING: {
						requireValue(args, "string");
						ByteString s = args.nextString();
						if (size < PackFormat.INTEGER_SIZE && s.length() >= 1L << (size * 8)) {
							throw new BadArgumentException(args.position(), name(),
									"string length does not fit in given size");
						}
						totalSize = checkedSize(totalSize, s.length());
						bytes.steps(size + (long) s.length());
						packInteger(result, s.length(), format.isLittleEndian(), size, false);
						write(result, s);
						break;
					}
					case ZSTR: {
						requireValue(args, "string");
						ByteString s = args.nextString();
						if (s.contains((byte) 0)) {
							throw new BadArgumentException(args.position(), name(), "string contains zeros");
						}
						totalSize = checkedSize(totalSize, s.length() + 1L);
						bytes.steps(s.length() + 1L);
						write(result, s);
						result.write(0);
						break;
					}
					case PADDING:
						bytes.step();
						result.write(0);
						break;
					default:
						break;
				}
			}
			context.getReturnBuffer().setTo(ByteString.of(result));
		}

		private static long checkedSize(long totalSize, long size) {
			if (totalSize + size > ByteString.MAX_LENGTH) {
				throw new LuaRuntimeException("resulting string too large");
			}
			return totalSize + size;
		}

		private static void padding(ByteArrayOutputStream result, int n) {
			for (int i = 0; i < n; i++) {
				result.write(0);
			}
		}

		private static void write(ByteArrayOutputStream result, ByteString s) {
			byte[] b = s.getBytes();
			result.write(b, 0, b.length);
		}

		/**
		 * As Lua's {@code packint}: an integer larger than a Lua integer has the sign of
		 * {@code n} in its extra bytes if {@code negative}.
		 */
		private static void packInteger(ByteArrayOutputStream result, long n, boolean little, int size,
				boolean negative) {
			byte[] buffer = new byte[size];
			for (int i = 0; i < size; i++) {
				byte b = i < PackFormat.INTEGER_SIZE
						? (byte) (n >>> (8 * i))
						: negative ? (byte) 0xff : 0;
				buffer[little ? i : size - 1 - i] = b;
			}
			result.write(buffer, 0, size);
		}

	}

	static class PackSize extends AbstractLibFunction {

		@Override
		protected String name() {
			return "packsize";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			PackFormat format = new PackFormat(args.nextString(), name());
			long totalSize = 0;
			while (format.hasNext()) {
				format.next(totalSize);
				long size = format.size() + (long) format.toAlign();
				if (totalSize > PackFormat.MAX_SIZE - size) {
					throw new BadArgumentException(1, name(), "format result too large");
				}
				totalSize += size;
				if (format.kind() == PackFormat.Kind.STRING || format.kind() == PackFormat.Kind.ZSTR) {
					throw new BadArgumentException(1, name(), "variable-length format");
				}
			}
			context.getReturnBuffer().setTo(totalSize);
		}

	}

	static class Rep extends AbstractLibFunction {

		@Override
		protected String name() {
			return "rep";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			ByteString s = args.nextString();
			long n = args.nextInteger();
			ByteString sep = Objects.requireNonNull(args.nextOptionalString(ByteString.empty()));

			final ByteString result;
			if (n > 0 && (s.length() > 0 || sep.length() > 0)) {
				// the result has at least n - 1 bytes (and the length below can't overflow)
				if (n - 1 > ByteString.MAX_LENGTH) {
					throw new LuaRuntimeException("resulting string too large");
				}
				long length = (long) s.length() * n + (long) sep.length() * (n - 1);
				if (length > ByteString.MAX_LENGTH) {
					throw new LuaRuntimeException("resulting string too large");
				}

				// charges the whole work before it is done, so that the scheduler can stop a call
				// that would take too long before it allocates the result
				WorkMeter.forBytes(context).steps(length);
				result = s.repeat((int) n, sep);
			}
			else {
				result = ByteString.empty();
			}

			context.getReturnBuffer().setTo(result);
		}

	}

	static class Reverse extends AbstractLibFunction {

		@Override
		protected String name() {
			return "reverse";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			ByteString s = args.nextString();
			chargeConversion(context, s.lengthEstimate());

			byte[] bytes = s.getBytes();
			for (int i = 0; i < bytes.length / 2; i++) {
				int j = bytes.length - 1 - i;

				byte tmp = bytes[i];
				bytes[i] = bytes[j];
				bytes[j] = tmp;
			}

			ByteString result = ByteString.copyOf(bytes);

			context.getReturnBuffer().setTo(result);
		}

	}

	static class Sub extends AbstractLibFunction {

		@Override
		protected String name() {
			return "sub";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			ByteString s = args.nextString();
			long i = args.nextInteger();
			long j = args.nextOptionalInteger(-1);

			int len = s.length();
			i = lowerBound(i, len) - 1;
			j = upperBound(j, len);

			final ByteString result;
			if (i < j) {
				// charged before the copy
				WorkMeter.chargeBytes(context, j - i);
				result = s.substring((int) i, (int) j);
			}
			else {
				result = ByteString.empty();
			}

			context.getReturnBuffer().setTo(result);
		}

	}

	static class Unpack extends AbstractLibFunction {

		@Override
		protected String name() {
			return "unpack";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			PackFormat format = new PackFormat(args.nextString(), name());
			ByteString data = args.nextString();
			long length = data.length();
			long init = args.nextOptionalInteger(1L);
			// as Lua: a negative position counts from the end, and 0 is out of the string
			long pos = (init >= 0 ? init : -init > length ? 0 : length + init + 1) - 1;
			if (pos < 0 || pos > length) {
				throw new BadArgumentException(3, name(), "initial position out of string");
			}
			// charges the bytes of each value before it is unpacked
			WorkMeter bytes = WorkMeter.forBytes(context);
			List<Object> result = new ArrayList<>();
			while (format.hasNext()) {
				format.next(pos);
				int size = format.size();
				if (format.toAlign() + (long) size > length - pos) {
					throw new BadArgumentException(2, name(), "data string too short");
				}
				if (result.size() + 2 > MAX_UNPACK_VALUES) {
					// room for a value and the position; Lua's message overflows its stack as well,
					// which leaves only "stack overflow"
					throw LuaRuntimeException.ofErrorObject("stack overflow");
				}
				pos += format.toAlign();
				bytes.steps(size);
				switch (Objects.requireNonNull(format.kind())) {
					case INT:
					case UINT:
						result.add(unpackInteger(data, (int) pos, format.isLittleEndian(), size,
								format.kind() == PackFormat.Kind.INT));
						break;
					case FLOAT: {
						long bits = unpackInteger(data, (int) pos, format.isLittleEndian(), size, false);
						result.add(size == 4
								? (double) Float.intBitsToFloat((int) bits)
								: Double.longBitsToDouble(bits));
						break;
					}
					case CHAR:
						result.add(data.substring((int) pos, (int) pos + size));
						break;
					case STRING: {
						long n = unpackInteger(data, (int) pos, format.isLittleEndian(), size, false);
						if (n < 0 || n > length - pos - size) {
							throw new BadArgumentException(2, name(), "data string too short");
						}
						bytes.steps(n);
						result.add(data.substring((int) pos + size, (int) (pos + size + n)));
						pos += n;
						break;
					}
					case ZSTR: {
						// as Lua: up to the end of the string if it has no zero
						int end = (int) pos;
						while (end < length && data.byteAt(end) != 0) {
							end++;
						}
						bytes.steps(end - pos);
						result.add(data.substring((int) pos, end));
						pos = end + 1;
						break;
					}
					default:
						break;
				}
				pos += size;
			}
			result.add(pos + 1);
			context.getReturnBuffer().setToContentsOf(result);
		}

		/**
		 * As Lua's {@code unpackint}: an integer larger than a Lua integer must have the sign of
		 * its value in its extra bytes.
		 */
		private static long unpackInteger(ByteString data, int pos, boolean little, int size,
				boolean signed) {
			long result = 0;
			int limit = Math.min(size, PackFormat.INTEGER_SIZE);
			for (int i = limit - 1; i >= 0; i--) {
				result <<= 8;
				result |= data.byteAt(pos + (little ? i : size - 1 - i)) & 0xff;
			}
			if (size < PackFormat.INTEGER_SIZE) {
				if (signed) {
					long mask = 1L << (size * 8 - 1);
					result = (result ^ mask) - mask;
				}
			}
			else if (size > PackFormat.INTEGER_SIZE) {
				int extra = !signed || result >= 0 ? 0 : 0xff;
				for (int i = limit; i < size; i++) {
					if ((data.byteAt(pos + (little ? i : size - 1 - i)) & 0xff) != extra) {
						throw new LuaRuntimeException(size + "-byte integer does not fit into Lua Integer");
					}
				}
			}
			return result;
		}

	}

	static class Upper extends AbstractLibFunction {

		@Override
		protected String name() {
			return "upper";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			ByteString s = args.nextString();
			context.getReturnBuffer().setTo(toUpperCase(context, s));
		}

	}

}
