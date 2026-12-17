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

import net.sandius.rembulan.runtime.ExecutionContext;
import net.sandius.rembulan.runtime.WorkMeter;
import net.sandius.rembulan.util.Check;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Patterns in Lua are described by regular strings, which are interpreted as patterns by the
 * pattern-matching functions {@link StringLib#FIND {@code string.find}},
 * {@link StringLib#GMATCH {@code string.gmatch}}, {@link StringLib#GSUB {@code string.gsub}},
 * and {@link StringLib#MATCH {@code string.match}}. This section describes the syntax and the
 * meaning (that is, what they match) of these strings.
 *
 * <h2>Character Class:</h2>
 *
 * <p>A <i>character class</i> is used to represent a set of characters. The following
 * combinations are allowed in describing a character class:</p>
 *
 * <ul>
 *   <li><b><i>x</i></b>: (where <i>x</i> is not one of the <i>magic characters</i>
 *     {@code ^$()%.[]*+-?}) represents the character <i>x</i> itself.</li>
 *   <li><b>{@code .}</b>: (a dot) represents all characters.</li>
 *   <li><b>{@code %a}</b>: represents all letters.</li>
 *   <li><b>{@code %c}</b>: represents all control characters.</li>
 *   <li><b>{@code %d}</b>: represents all digits.</li>
 *   <li><b>{@code %g}</b>: represents all printable characters except space.</li>
 *   <li><b>{@code %l}</b>: represents all lowercase letters.</li>
 *   <li><b>{@code %p}</b>: represents all punctuation characters.</li>
 *   <li><b>{@code %s}</b>: represents all space characters.</li>
 *   <li><b>{@code %u}</b>: represents all uppercase letters.</li>
 *   <li><b>{@code %w}</b>: represents all alphanumeric characters.</li>
 *   <li><b>{@code %x}</b>: represents all hexadecimal digits.</li>
 *   <li><b><code>%<i>x</i></code></b>: (where <i>x</i> is any non-alphanumeric character)
 *     represents the character <i>x</i>. This is the standard way to escape the magic
 *     characters. Any non-alphanumeric character (including all punctuation characters, even
 *     the non-magical) can be preceded by a {@code '%'} when used to represent itself in a
 *     pattern.</li>
 *   <li><b><code>[<i>set</i>]</code></b>: represents the class which is the union of all
 *     characters in set. A range of characters can be specified by separating the end
 *     characters of the range, in ascending order, with a {@code '-'}. All classes
 *     <code>%<i>x</i></code> described above can also be used as components in <i>set</i>. All
 *     other characters in set represent themselves. For example, {@code [%w_]} (or
 *     {@code [_%w]}) represents all alphanumeric characters plus the underscore, {@code [0-7]}
 *     represents the octal digits, and {@code [0-7%l%-]} represents the octal digits plus the
 *     lowercase letters plus the {@code '-'} character.
 *
 * <p>You can put a closing square bracket in a set by positioning it as the first character in
 * the set. You can put an hyphen in a set by positioning it as the first or the last character
 * in the set. (You can also use an escape for both cases.)</p>
 *
 * <p>The interaction between ranges and classes is not defined. Therefore, patterns like
 * {@code [%a-z]} or {@code [a-%%]} have no meaning.</p></li>
 *
 *   <li><b><code>[^<i>set</i>]</code></b>: represents the complement of <i>set</i>, where
 *     <i>set</i> is interpreted as above.</li>
 * </ul>
 *
 * <p>For all classes represented by single letters ({@code %a}, {@code %c}, etc.), the
 * corresponding uppercase letter represents the complement of the class. For instance,
 * {@code %S} represents all non-space characters.</p>
 *
 * The definitions of letter, space, and other character groups are those of the C locale, so a
 * byte from 128 on belongs to none of them.
 *
 * <p>A pattern works on bytes, as a Lua string holds bytes. So a character that UTF-8 encodes
 * as two bytes is two characters here, and positions count bytes. This class gets its strings
 * raw, with one {@code char} for each byte: see
 * {@link net.sandius.rembulan.ByteString#toRawString()}.</p>
 *
 * <h2>Pattern Item:</h2>
 *
 * <p>A <i>pattern item</i> can be</p>
 *
 * <ul>
 *   <li>a single character class, which matches any single character in the class;</li>
 *   <li>a single character class followed by {@code '*'}, which matches zero or more
 *     repetitions of characters in the class. These repetition items will always match the
 *     longest possible sequence;</li>
 *   <li>a single character class followed by {@code '+'}, which matches one or more repetitions
 *     of characters in the class. These repetition items will always match the longest possible
 *     sequence;</li>
 *   <li>a single character class followed by {@code '-'}, which also matches zero or more
 *     repetitions of characters in the class. Unlike {@code '*'}, these repetition items will
 *     always match the shortest possible sequence;</li>
 *   <li>a single character class followed by {@code '?'}, which matches zero or one occurrence
 *     of a character in the class. It always matches one occurrence if possible;</li>
 *   <li><code>%<i>n</i></code>, for <i>n</i> between 1 and 9; such item matches a substring
 *     equal to the <i>n</i>-th captured string (see below);</li>
 *   <li><code>%b<i>xy</i></code>, where <i>x</i> and <i>y</i> are two distinct characters; such
 *     item matches strings that start with <i>x</i>, end with <i>y</i>, and where the <i>x</i>
 *     and <i>y</i> are <i>balanced</i>. This means that, if one reads the string from left to
 *     right, counting +1 for an <i>x</i> and -1 for a <i>y</i>, the ending <i>y</i> is the
 *     first <i>y</i> where the count reaches 0. For instance, the item {@code %b()} matches
 *     expressions with balanced parentheses.</li>
 *   <li><code>%f[<i>set</i>]</code>, a <i>frontier pattern</i>; such item matches an empty
 *     string at any position such that the next character belongs to <i>set</i> and the
 *     previous character does not belong to set. The set <i>set</i> is interpreted as
 *     previously described. The beginning and the end of the subject are handled as if they
 *     were the character {@code '\0'}.</li>
 * </ul>
 *
 * <h2>Pattern:</h2>
 *
 * <p>A <i>pattern</i> is a sequence of pattern items. A caret {@code '^'} at the beginning of a
 * pattern anchors the match at the beginning of the subject string. A {@code '$'} at the end of
 * a pattern anchors the match at the end of the subject string. At other positions, {@code '^'}
 * and {@code '$'} have no special meaning and represent themselves.</p>
 *
 * <h2>Captures:</h2>
 *
 * <p>A pattern can contain sub-patterns enclosed in parentheses; they describe <i>captures</i>.
 * When a match succeeds, the substrings of the subject string that match captures are stored
 * (<i>captured</i>) for future use. Captures are numbered according to their left parentheses.
 * For instance, in the pattern {@code "(a*(.)%w(%s*))"}, the part of the string matching
 * {@code "a*(.)%w(%s*)"} is stored as the first capture (and therefore has number 1); the
 * character matching {@code "."} is captured with number 2, and the part matching {@code "%s*"}
 * has number 3.</p>
 *
 * <p>As a special case, the empty capture {@code ()} captures the current string position (a
 * number). For instance, if we apply the pattern {@code "()aa()"} on the string
 * {@code "flaaap"}, there will be two captures: 3 and 5.</p>
 *
 * <h2>Errors:</h2>
 *
 * <p>A malformed pattern raises the error of Lua 5.3 (e.g. "malformed pattern (missing ']')"),
 * as do more than 32 captures ("too many captures") and a match in more than 200 nested matches
 * ("pattern too complex"). Unlike Lua, which raises the error of a malformed pattern only when the
 * match reaches the malformed part, this class checks the whole pattern before it matches. An
 * unfinished capture, as in Lua, is an error ("unfinished capture") only when its value is used
 * (see {@link Match#captures()}).</p>
 */
public class StringPattern {

	private final List<PI> items;
	private final int numCaptures;
	private final boolean anchored;

	private StringPattern(List<PI> items, int numCaptures, boolean anchored) {

		this.items = Objects.requireNonNull(items);
		this.numCaptures = Check.nonNegative(numCaptures);
		this.anchored = anchored;
	}

	/**
	 * Returns {@code true} if this pattern starts with a caret {@code '^'}: a match must begin
	 * where the search starts.
	 *
	 * @return  {@code true} if this pattern is anchored
	 */
	public boolean isAnchored() {
		return anchored;
	}

	private static final String MAGIC_CHARS = "^$()%.[]*+-?";

	private static boolean isMagic(char c) {
		return MAGIC_CHARS.indexOf(c) != -1;
	}

	private static boolean isUpper(char c) {
		return c >= 'A' && c <= 'Z';
	}

	private static boolean isLower(char c) {
		return c >= 'a' && c <= 'z';
	}

	private static boolean isDigit(char c) {
		return c >= '0' && c <= '9';
	}

	private static boolean isAlpha(char c) {
		return isUpper(c) || isLower(c);
	}

	private static boolean isAlnum(char c) {
		return isAlpha(c) || isDigit(c);
	}

	private static boolean isGraph(char c) {
		return c > ' ' && c < 127;
	}

	public static class Match {

		private final String originalString;
		private final int beginIndex;
		private final int endIndex;
		private final List<Object> captures;

		protected Match(String originalString, int beginIndex, int endIndex, List<Object> captures) {
			this.originalString = Objects.requireNonNull(originalString);
			this.beginIndex = beginIndex;
			this.endIndex = endIndex;
			this.captures = Objects.requireNonNull(captures);
		}

		public String originalString() {
			return originalString;
		}

		public int beginIndex() {
			return beginIndex;
		}

		public int endIndex() {
			return endIndex;
		}

		public String fullMatch() {
			return originalString.substring(beginIndex, endIndex);
		}

		/**
		 * Returns the captures of this match: a capture is a string, a position (a {@code Long})
		 * or {@code null} if it is unfinished (its {@code '('} has no {@code ')'}).
		 *
		 * @return  the captures of this match
		 */
		public List<Object> captures() {
			return captures;
		}

	}

	// returns null to signal no-match
	public @Nullable Match match(String s, int fromIndex) {
		return match(s, fromIndex, (ExecutionContext) null);
	}

	/**
	 * Like {@link #match(String, int)}, but charges the steps of the match to {@code context}
	 * (see {@link ExecutionContext#registerTicksUnpausable(int)}), so that the scheduler can
	 * stop a match that takes too long.
	 *
	 * @param context  the context to charge, or {@code null} to charge nothing
	 */
	public @Nullable Match match(String s, int fromIndex, @Nullable ExecutionContext context) {
		return match(s, fromIndex, WorkMeter.forPatternSteps(context));
	}

	// returns null to signal no-match
	@Nullable Match match(String s, int fromIndex, WorkMeter meter) {
		// iterate one character beyond the last one: empty matches succeed at EOS
		while (fromIndex >= 0 && fromIndex <= s.length()) {
			meter.steps(WorkMeter.PATTERN_STEPS_PER_POSITION);
			MatchState ms = new MatchState(items, s, fromIndex, meter);
			int result = ms.start();
			if (result != NO_MATCH) {
				// got a match
				return new Match(s, fromIndex, result, Collections.unmodifiableList(Arrays.asList(ms.cap)));
			}
			else if (anchored) {
				// no match where the search starts: an anchored pattern can't match elsewhere
				break;
			}
			else {
				// no match: skip the first character and try again
				fromIndex += 1;
			}
		}

		// no match
		return null;
	}

	static class CharacterSet {

		private final List<SetElement> elements;

		CharacterSet(List<SetElement> elements) {
			this.elements = Objects.requireNonNull(elements);
		}

		@Override
		public String toString() {
			StringBuilder bld = new StringBuilder();
			for (SetElement element : elements) {
				bld.append(element);
			}
			return bld.toString();
		}

		public boolean matches(char c) {
			for (SetElement elem : elements) {
				if (elem.matches(c)) {
					return true;
				}
			}
			return false;
		}

		static abstract class SetElement {

			public abstract boolean matches(char c);

		}

		static class RangeSetElement extends SetElement {

			private final char min;
			private final char max;

			RangeSetElement(char min, char max) {
				this.min = min;
				this.max = max;
			}

			@Override
			public String toString() {
				return min + "-" + max;
			}

			@Override
			public boolean matches(char c) {
				return c >= min && c <= max;
			}

		}

		static class CharacterClassSetElement extends SetElement {

			private final CC ccl;

			CharacterClassSetElement(CC ccl) {
				this.ccl = Objects.requireNonNull(ccl);
			}

			@Override
			public String toString() {
				return ccl.toString();
			}

			@Override
			public boolean matches(char c) {
				return ccl.matches(c);
			}

		}

	}

	static abstract class CC {

		public abstract boolean matches(int c);

	}

	static class CC_lit extends CC {

		private final char ch;

		CC_lit(char ch) {
			this.ch = ch;
		}

		@Override
		public String toString() {
			return (isMagic(ch) ? "%" : "") + Character.toString(ch);
		}

		@Override
		public boolean matches(int c) {
			return c >= 0 && ch == (char) c;
		}

	}

	static class CC_spec extends CC {

		enum ClassDesc {

			ALL("."), // .
			LETTERS("%a"), // %a
			LOWERCASE_LETTERS("%l"), // %l
			UPPERCASE_LETTERS("%u"), // %u
			DECIMAL_DIGITS("%d"), // %d
			HEXADECIMAL_DIGITS("%x"), // %x
			ALPHANUMERIC("%w"), // %w
			SPACE("%s"), // %s
			CONTROL_CHARS("%c"), // %c
			PUNCTUATION("%p"), // %p
			NULL_BYTE("%z"), // %z
			PRINTABLE_EXCEPT_SPACE("%g"); // %g

			private final String s;

			ClassDesc(String s) {
				this.s = Objects.requireNonNull(s);
			}

			@Override
			public String toString() {
				return s;
			}

		}

		private final ClassDesc desc;
		private final boolean complement;

		CC_spec(ClassDesc desc, boolean complement) {
			Check.isFalse(desc == ClassDesc.ALL && complement);
			this.desc = Objects.requireNonNull(desc);
			this.complement = complement;
		}

		@Override
		public String toString() {
			String s = desc.toString();
			return complement ? s.toUpperCase() : s;
		}

		@Override
		public boolean matches(int c) {
			if (c >= 0) {
				if (desc == ClassDesc.ALL) {
					return true;
				}
				else {
					char ch = (char) c;
					switch (desc) {
						case LETTERS:
							return complement != isAlpha(ch);
						case LOWERCASE_LETTERS:
							return complement != isLower(ch);
						case UPPERCASE_LETTERS:
							return complement != isUpper(ch);
						case DECIMAL_DIGITS:
							return complement != isDigit(ch);
						case HEXADECIMAL_DIGITS:
							return complement != (isDigit(ch) || (ch >= 'a' && ch <= 'f')
									|| (ch >= 'A' && ch <= 'F'));
						case ALPHANUMERIC:
							return complement != isAlnum(ch);
						case SPACE:
							return complement != (ch == ' ' || (ch >= '\t' && ch <= '\r'));
						case CONTROL_CHARS:
							return complement != (ch < ' ' || ch == 127);
						case PUNCTUATION:
							return complement != (isGraph(ch) && !isAlnum(ch));
						case NULL_BYTE:
							return (complement != (c == 0));
						case PRINTABLE_EXCEPT_SPACE:
							return complement != isGraph(ch);

						default:
							throw new IllegalStateException();
					}
				}
			}
			else {
				return false;
			}
		}

	}

	static class CC_set extends CC {

		private final CharacterSet cs;
		private final boolean complement;

		CC_set(CharacterSet cs, boolean complement) {
			this.cs = Objects.requireNonNull(cs);
			this.complement = complement;
		}

		@Override
		public String toString() {
			return (complement ? "[^" : "[") + cs.toString() + "]";
		}

		@Override
		public boolean matches(int c) {
			return c >= 0 && complement != cs.matches((char) c);
		}

	}

	enum Repeat {

		EXACTLY_ONCE(""), // no modifier
		LONGEST_ZERO_OR_MORE("*"), // *
		SHORTEST_ZERO_OR_MORE("-"), // -
		ONE_OR_MORE("+"), // +
		AT_MOST_ONCE("?"); // ?

		private final String s;

		Repeat(String s) {
			this.s = Objects.requireNonNull(s);
		}

		@Override
		public String toString() {
			return s;
		}

	}

	class MatchState {
		private final int piIdx;
		private final List<PI> pis;
		private final String str;
		private final int strIdx;
		private final int[] capBegin;
		private final Object[] cap;
		private final WorkMeter meter;
		// the nested matches it is in, as Lua counts them (see nextNested)
		private final int depth;

		MatchState(int piIdx, List<PI> pis, String str, int strIdx, int[] capBegin, Object[] cap,
				WorkMeter meter, int depth) {
			this.piIdx = piIdx;
			this.pis = Objects.requireNonNull(pis);
			this.str = Objects.requireNonNull(str);
			this.strIdx = strIdx;
			this.capBegin = Objects.requireNonNull(capBegin);
			this.cap = Objects.requireNonNull(cap);
			this.meter = Objects.requireNonNull(meter);
			this.depth = depth;
		}

		MatchState(List<PI> pis, String str, int strIdx, WorkMeter meter) {
			this(0, pis, str, strIdx, new int[numCaptures], new Object[numCaptures], meter, 1);
		}

		private PI pi() {
			return pis.get(piIdx);
		}

		private @Nullable MatchState nextState(int strIdx, int depth) {
			if (piIdx + 1 < pis.size()) {
				return new MatchState(piIdx + 1, pis, str, strIdx, capBegin, cap, meter, depth);
			}
			else {
				return null;
			}
		}

		public int start() {
			if (pis.isEmpty()) {
				return strIdx;
			}
			else {
				return matchItems();
			}
		}

		public int next(int strIdx) {
			return continueCode(strIdx);
		}

		/**
		 * Matches the rest of the pattern at {@code strIdx} in a nested match, as Lua does after a
		 * capture begins or ends, and for each length that a repetition ({@code ?}, {@code *},
		 * {@code +}, {@code -}) tries after it has matched a character. As in Lua, a match fails
		 * with "pattern too complex" in more than 200 nested matches.
		 */
		public int nextNested(int strIdx) {
			if (depth >= MAX_MATCH_DEPTH) {
				throw new IllegalArgumentException("pattern too complex");
			}
			meter.steps(1);
			MatchState ms = nextState(strIdx, depth + 1);
			if (ms != null) {
				return ms.matchItems();
			}
			else {
				return strIdx;
			}
		}

		// matches the item of this state and the items after it, one after another
		private int matchItems() {
			MatchState ms = this;
			while (true) {
				int result = ms.pi().match(ms);
				if (result >= NO_MATCH) {
					// the item has matched the rest of the pattern itself, or nothing matched
					return result;
				}
				meter.steps(1);
				int strIdx = strIdxOf(result);
				ms = ms.nextState(strIdx, ms.depth);
				if (ms == null) {
					return strIdx;
				}
			}
		}

		public int peek(int pos) {
			return pos >= 0 && pos < str.length() ? str.charAt(pos) : -1;
		}

		public int peek() {
			return peek(strIdx);
		}

	}

	static abstract class PI {

		/**
		 * Matches this item, and the rest of the pattern after it, at the position of {@code ms}.
		 * Returns the end of the match, {@code NO_MATCH}, or, if this item has matched in one way
		 * only, the value of {@link MatchState#next(int)} for the position after it: as in Lua, the
		 * loop of {@code matchItems} then goes on with the next item, without a nested match.
		 */
		public abstract int match(MatchState ms);

	}

	private static final int NO_MATCH = -1;

	// what MatchState.next(int) returns for strIdx: a value below NO_MATCH
	private static int continueCode(int strIdx) {
		return NO_MATCH - 1 - strIdx;
	}

	// the strIdx of a continueCode
	private static int strIdxOf(int code) {
		return NO_MATCH - 1 - code;
	}

	/** As Lua's {@code MAXCCALLS}: the nested matches of a match. */
	static final int MAX_MATCH_DEPTH = 200;

	/** As Lua's {@code LUA_MAXCAPTURES}. */
	static final int MAX_CAPTURES = 32;

	private static final PI_eos PI_EOS = new PI_eos();

	static class PI_eos extends PI {

		@Override
		public String toString() {
			return "$";
		}

		@Override
		public int match(MatchState ms) {
			if (ms.strIdx == ms.str.length()) {
				return ms.next(ms.strIdx);
			}
			else {
				return NO_MATCH;
			}
		}

	}

	static class PI_cc extends PI {

		private final CC ccl;
		private final Repeat mod;

		PI_cc(CC ccl, Repeat mod) {
			this.ccl = Objects.requireNonNull(ccl);
			this.mod = Objects.requireNonNull(mod);
		}

		@Override
		public String toString() {
			return ccl.toString() + mod.toString();
		}

		@Override
		public int match(MatchState ms) {
			switch (mod) {

				case EXACTLY_ONCE: {
					int c = ms.peek();
					if (ccl.matches(c)) {
						return ms.next(ms.strIdx + 1);
					}
					else {
						return NO_MATCH;
					}
				}

				case LONGEST_ZERO_OR_MORE: {
					final int min = ms.strIdx;
					final int max;

					{
						int i = min;
						while (ccl.matches(ms.peek(i))) {
							i++;
						}
						max = i;
						ms.meter.steps(max - min);
					}

					if (max == min) {
						return ms.next(min);
					}
					for (int j = max; j >= min; j--) {
						int nxt = ms.nextNested(j);
						if (nxt != NO_MATCH) {
							return nxt;
						}
					}

					return NO_MATCH;
				}

				case SHORTEST_ZERO_OR_MORE: {
					final int min = ms.strIdx;
					final int max;

					{
						int i = min;
						while (ccl.matches(ms.peek(i))) {
							i++;
						}
						max = i;
						ms.meter.steps(max - min);
					}

					if (max == min) {
						return ms.next(min);
					}
					// up to max included: the rest may only match after the whole run
					for (int j = min; j <= max; j++) {
						int nxt = ms.nextNested(j);
						if (nxt != NO_MATCH) {
							return nxt;
						}
					}

					return NO_MATCH;
				}

				case ONE_OR_MORE: {
					int c = ms.peek();
					if (ccl.matches(c)) {
						final int min = ms.strIdx + 1;
						final int max;

						{
							int i = min;
							while (ccl.matches(ms.peek(i))) {
								i++;
							}
							max = i;
							ms.meter.steps(max - min);
						}

						for (int j = max; j >= min; j--) {
							int nxt = ms.nextNested(j);
							if (nxt != NO_MATCH) {
								return nxt;
							}
						}

						return NO_MATCH;
					}
					else {
						return NO_MATCH;
					}
				}

				case AT_MOST_ONCE: {
					int c = ms.peek();
					if (ccl.matches(c)) {
						int nxt = ms.nextNested(ms.strIdx + 1);
						if (nxt != NO_MATCH) {
							return nxt;
						}
						// else fall through and try without this character
					}

					return ms.next(ms.strIdx);
				}

				default:
					// should not happen
					throw new IllegalStateException();
			}
		}

	}

	// %1, %2, ..., %9
	static class PI_cmatch extends PI {

		private final int index;

		PI_cmatch(int index) {
			this.index = Check.inRange(index, 1, 9);
		}

		@Override
		public String toString() {
			return "%" + index;
		}

		@Override
		public int match(MatchState ms) {
			Object o = ms.cap[index - 1];

			if (o instanceof String) {
				String cs = (String) o;
				// comparing a character costs about an eighth of a step
				ms.meter.steps(1 + cs.length() / 8);
				int offset = ms.strIdx;
				for (int i = 0; i < cs.length(); i++) {
					if (offset + i >= ms.str.length()) {
						// EOS
						return NO_MATCH;
					}

					if (ms.str.charAt(offset + i) != cs.charAt(i)) {
						// non-matching character
						return NO_MATCH;
					}
				}

				return ms.next(offset + cs.length());
			}
			else {
				// don't match positions
				return NO_MATCH;
			}
		}

	}

	// %bxy
	static class PI_balanced extends PI {

		private final char first;
		private final char second;

		PI_balanced(char first, char second) {
			this.first = first;
			this.second = second;
		}

		@Override
		public String toString() {
			return "%b" + first + second;
		}

		@Override
		public int match(MatchState ms) {
			int idx = ms.strIdx;

			if (idx >= ms.str.length() || ms.str.charAt(idx) != first) {
				return NO_MATCH;
			}

			int balance = 0;
			while (idx < ms.str.length()) {
				// a character costs about a quarter of a step
				if (((idx - ms.strIdx) & 3) == 0) {
					ms.meter.steps(1);
				}
				char c = ms.str.charAt(idx);
				// an open match closes first, so the same character can open and close
				if (c == second && balance > 0) {
					balance -= 1;
				}
				else if (c == first) {
					balance += 1;
				}

				idx++;

				if (balance == 0) {
					// the first balanced position only, a later one is not tried
					return ms.next(idx);
				}
			}

			// not balanced
			return NO_MATCH;
		}

	}

	// %f[set]
	static class PI_frontier extends PI {

		private final CharacterSet cs;
		private final boolean complement;

		PI_frontier(CharacterSet cs, boolean complement) {
			this.cs = Objects.requireNonNull(cs);
			this.complement = complement;
		}

		@Override
		public String toString() {
			return "%f[" + (complement ? "^" : "") + cs.toString() + "]";
		}

		private boolean inSet(char c) {
			return cs.matches(c) != complement;
		}

		@Override
		public int match(MatchState ms) {
			// as in Lua, the positions before the first and after the last character hold '\0'
			char c = ms.strIdx > 0 ? ms.str.charAt(ms.strIdx - 1) : '\0';
			char d = ms.strIdx < ms.str.length() ? ms.str.charAt(ms.strIdx) : '\0';
			if (!inSet(c) && inSet(d)) {
				return ms.next(ms.strIdx);
			}
			else {
				return NO_MATCH;
			}
		}

	}

	// (pattern)
	static abstract class PI_capture extends PI {

		protected final int index;

		PI_capture(int index) {
			this.index = Check.positive(index);
		}

	}

	static class PI_capture_pos extends PI_capture {

		PI_capture_pos(int index) {
			super(index);
		}

		@Override
		public String toString() {
			return "()";
		}

		@Override
		public int match(MatchState ms) {
			ms.cap[index - 1] = Long.valueOf(ms.strIdx + 1);
			return ms.nextNested(ms.strIdx);
		}

	}

	static class PI_capture_begin extends PI_capture {

		PI_capture_begin(int index) {
			super(index);
		}

		@Override
		public String toString() {
			return "(";
		}

		@Override
		public int match(MatchState ms) {
			ms.capBegin[index - 1] = ms.strIdx;
			return ms.nextNested(ms.strIdx);
		}

	}

	static class PI_capture_end extends PI_capture {

		PI_capture_end(int index) {
			super(index);
		}

		@Override
		public String toString() {
			return ")";
		}

		@Override
		public int match(MatchState ms) {
			int endIdx = Math.min(ms.str.length(), ms.strIdx);
			String s = ms.str.substring(ms.capBegin[index - 1], endIdx);
			ms.cap[index - 1] = s;
			return ms.nextNested(ms.strIdx);
		}

	}

	static class PatternBuilder {

		private final String pattern;
		private final boolean anchoredBegin;
		private int index;
		private int nextCaptureIndex;
		private Set<Integer> assignedCaptures;

		PatternBuilder(String pattern, boolean ignoreCaret) {
			final boolean anchoredBegin;

			// an ignored caret is an ordinary character
			if (!ignoreCaret && pattern.startsWith("^")) {
				pattern = pattern.substring(1);
				anchoredBegin = true;
			}
			else {
				anchoredBegin = false;
			}

			this.pattern = Objects.requireNonNull(pattern);
			this.anchoredBegin = anchoredBegin;

			this.index = 0;
			this.nextCaptureIndex = 1;
			assignedCaptures = new HashSet<>();
		}

		private static RuntimeException parseError(String message) {
			return new IllegalArgumentException(message);
		}

		private char peek() {
			if (index < pattern.length()) {
				return pattern.charAt(index);
			}
			else {
				throw parseError("malformed pattern (ends unexpectedly)");
			}
		}

		private String pretty(int idx) {
			// assuming idx >= 0
			return idx < pattern.length() ? "'" + pattern.charAt(idx) + "'" : "<eos>";
		}

		private boolean isEos() {
			return index >= pattern.length();
		}

		private void consume(String s) {
			for (int i = 0; i < s.length(); i++) {
				consume(s.charAt(i));
			}
		}

		private void consume(char c) {
			if (index < pattern.length() && pattern.charAt(index) == c) {
				index += 1;
			}
			else {
				throw parseError("malformed pattern (expected '" + c + "', got " + pretty(index) + ")");
			}
		}

		private char next() {
			char c = peek();
			index++;
			return c;
		}

		private void skip(int offset) {
			index += offset;
		}

		private Repeat repeat() {
			if (!isEos()) {
				char d = peek();
				switch (d) {
					case '+':
						skip(1);
						return Repeat.ONE_OR_MORE;
					case '*':
						skip(1);
						return Repeat.LONGEST_ZERO_OR_MORE;
					case '-':
						skip(1);
						return Repeat.SHORTEST_ZERO_OR_MORE;
					case '?':
						skip(1);
						return Repeat.AT_MOST_ONCE;
				}
			}

			return Repeat.EXACTLY_ONCE;
		}

		private CharacterSet.SetElement characterSetElement(int end) {
			CC ccl = tryEscapedCC();
			if (ccl != null) {
				return new CharacterSet.CharacterClassSetElement(ccl);
			}
			else {
				// not escaped
				char c = next();
				// as in Lua, a '-' is a range only if the range ends before the set does
				if (index + 1 < end && peek() == '-') {
					// it's a range
					consume("-");
					char d = next();
					return new CharacterSet.RangeSetElement(c, d);
				}
				else {
					// not a range — inside [...] magic characters are literals, so bypass isMagic check
					return new CharacterSet.CharacterClassSetElement(new CC_lit(c));
				}
			}
		}

		// the set body that begins here, and its ']'
		private CharacterSet characterSetBody() {
			int end = setEnd();
			List<CharacterSet.SetElement> elems = new ArrayList<>();
			while (index < end) {
				elems.add(characterSetElement(end));
			}
			// as in Lua, an escape right before the ']' may have taken it as its character
			index = end + 1;

			return new CharacterSet(Collections.unmodifiableList(elems));
		}

		// the index of the ']' that ends the set body that begins here, as Lua finds it: the
		// first character of a set belongs to it, even a ']', and so does an escaped one
		private int setEnd() {
			int i = index;
			do {
				if (i >= pattern.length()) {
					throw parseError("malformed pattern (missing ']')");
				}
				if (pattern.charAt(i++) == '%' && i < pattern.length()) {
					i++;  // an escaped character, even a ']'
				}
			} while (i >= pattern.length() || pattern.charAt(i) != ']');
			return i;
		}

		private void PI_frontier(List<PI> pis) {
			consume("%f");
			if (!continuesWith("[")) {
				throw parseError("missing '[' after '%f' in pattern");
			}
			consume("[");
			boolean complement = false;
			if (continuesWith("^")) {
				consume("^");
				complement = true;
			}
			CharacterSet cs = characterSetBody();
			pis.add(new PI_frontier(cs, complement));
		}

		private void PI_balanced(List<PI> pis) {
			consume("%b");
			if (index + 1 >= pattern.length()) {
				throw parseError("malformed pattern (missing arguments to '%b')");
			}
			char x = next();
			char y = next();
			pis.add(new PI_balanced(x, y));
		}

		private void PI_cmatch(List<PI> pis) {
			consume("%");
			char c = next();
			if (c >= '1' && c <= '9') {
				int cidx = (int) c - (int) '0';
				// "(()%1)" and "()%2" should be rejected, but "(()%2)" is ok
				if (!assignedCaptures.contains(cidx)) {
					throw parseError("invalid capture index %" + c);
				}
				else {
					pis.add(new PI_cmatch(cidx));
				}
			}
			else {
				// %0 is the whole match in a replacement string, but no capture
				throw parseError("invalid capture index %" + c);
			}
		}

		private int charAtOffset(int idx) {
			int j = index + idx;
			return j >= 0 && j < pattern.length() ? pattern.charAt(j) : -1;
		}

		private boolean continuesWith(String s) {
			for (int i = 0; i < s.length(); i++) {
				int j = index + i;
				if (j >= pattern.length() || s.charAt(i) != pattern.charAt(j)) {
					return false;
				}
			}
			return true;
		}

		private CC_lit CC_lit(char c) {
			// As in PUC-Lua, a magic character where it has no special meaning is an ordinary one: '$'
			// not at the end, '^' not at the start, a quantifier with nothing before it, a lone ']'.
			// Only a ')' without its '(' is an error.
			if (c == ')') {
				throw parseError("invalid pattern capture");
			}
			return new CC_lit(c);
		}

		private static CC_spec.@Nullable ClassDesc maybeClassDesc(int c) {
			switch (c) {
				case 'a':
					return CC_spec.ClassDesc.LETTERS;
				case 'c':
					return CC_spec.ClassDesc.CONTROL_CHARS;
				case 'd':
					return CC_spec.ClassDesc.DECIMAL_DIGITS;
				case 'g':
					return CC_spec.ClassDesc.PRINTABLE_EXCEPT_SPACE;
				case 'l':
					return CC_spec.ClassDesc.LOWERCASE_LETTERS;
				case 'p':
					return CC_spec.ClassDesc.PUNCTUATION;
				case 's':
					return CC_spec.ClassDesc.SPACE;
				case 'u':
					return CC_spec.ClassDesc.UPPERCASE_LETTERS;
				case 'w':
					return CC_spec.ClassDesc.ALPHANUMERIC;
				case 'x':
					return CC_spec.ClassDesc.HEXADECIMAL_DIGITS;
				case 'z':
					return CC_spec.ClassDesc.NULL_BYTE;
				default:
					return null;
			}
		}

		private @Nullable CC tryEscapedCC() {
			if (continuesWith("%")) {
				int o = charAtOffset(1);
				int lo = Character.toLowerCase(o);
				CC_spec.ClassDesc cd = maybeClassDesc(lo);
				if (cd != null) {
					consume("%");
					skip(1);
					return new CC_spec(cd, lo != o);
				}
				else {
					consume("%");
					if (isEos()) {
						throw parseError("malformed pattern (ends with '%')");
					}
					char c = next();
					return new CC_lit(c);
				}
			}
			else {
				return null;
			}
		}

		private CC cclass() {

			if (continuesWith("[^")) {
				consume("[^");
				CharacterSet cs = characterSetBody();
				return new CC_set(cs, true);
			}

			if (continuesWith("[")) {
				consume("[");
				CharacterSet cs = characterSetBody();
				return new CC_set(cs, false);
			}


			CC ccl = tryEscapedCC();

			if (ccl != null) {
				return ccl;
			}
			else {
				char c = next();
				if (c == '.') {
					return new CC_spec(CC_spec.ClassDesc.ALL, false);
				}
				else {
					return CC_lit(c);
				}
			}
		}

		private void PI_cc(List<PI> pis) {
			CC ccl = cclass();
			Repeat mod = repeat();
			pis.add(new PI_cc(ccl, mod));
		}

		private void PI(List<PI> pis) {
			if (continuesWith("(")) {
				PI_capture(pis);
			}
			else if (continuesWith("%f")) {
				PI_frontier(pis);
			}
			else if (continuesWith("%b")) {
				PI_balanced(pis);
			}
			else if (continuesWith("%") && charAtOffset(1) >= (int) '0'
					&& charAtOffset(1) <= (int) '9') {
						PI_cmatch(pis);
					}
			else if (continuesWith("$") && charAtOffset(1) == -1) {
				skip(1);
				pis.add(PI_EOS);
			}
			else {
				PI_cc(pis);
			}
		}

		private void PI_capture(List<PI> pis) {
			int capIdx = nextCaptureIndex++;
			if (capIdx > MAX_CAPTURES) {
				throw parseError("too many captures");
			}

			consume('(');
			List<PI> nested = new ArrayList<>();
			while (!isEos() && peek() != ')') {
				PI(nested);
			}
			if (isEos()) {
				// as in Lua, an unfinished capture is an error only when its value is used
				pis.add(new PI_capture_begin(capIdx));
				pis.addAll(nested);
				return;
			}
			consume(')');

			assignedCaptures.add(capIdx);

			if (nested.isEmpty()) {
				pis.add(new PI_capture_pos(capIdx));
			}
			else {
				pis.add(new PI_capture_begin(capIdx));
				pis.addAll(nested);
				pis.add(new PI_capture_end(capIdx));
			}
		}

		private StringPattern parse() {
			List<PI> items = new ArrayList<>();
			while (!isEos()) {
				PI(items);
			}
			items = Collections.unmodifiableList(items);

			return new StringPattern(items, nextCaptureIndex - 1, anchoredBegin);
		}

	}

	/**
	 * Returns the pattern that the string {@code pattern} describes.
	 *
	 * @param pattern  the pattern string, a character for each byte
	 * @param ignoreCaret  if {@code true}, a caret {@code '^'} at the start of the pattern is an
	 *                     ordinary character, not an anchor (as in {@code string.gmatch})
	 * @return  the pattern
	 */
	public static StringPattern fromString(String pattern, boolean ignoreCaret) {
		return new PatternBuilder(pattern, ignoreCaret).parse();
	}

	public static StringPattern fromString(String pattern) {
		return fromString(pattern, false);
	}

	private static String listOfPIToString(List<PI> items) {
		StringBuilder builder = new StringBuilder();
		for (PI pi : items) {
			builder.append(pi.toString());
		}
		return builder.toString();
	}

	@Override
	public String toString() {
		return listOfPIToString(items);
	}

}
