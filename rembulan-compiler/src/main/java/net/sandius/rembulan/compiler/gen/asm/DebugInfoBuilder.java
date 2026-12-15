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

package net.sandius.rembulan.compiler.gen.asm;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Collects the debug info of a compiled function while its code is emitted: for each resumption
 * point (where the function can be paused), its line and column, what kind of place it is, and
 * which registers hold what there. It is stored in the generated class as the static string field
 * {@value #FIELD_NAME}, read by {@code net.sandius.rembulan.runtime.DebugFrame} and
 * {@code net.sandius.rembulan.runtime.HotReload}; the function itself is described in
 * {@value #FUNCTION_FIELD_NAME} (see {@link #function}).
 *
 * <p>Positions are {@code <line>.<column>} (byte columns, 1 = the line's first byte; {@code 0.0}
 * if unknown). Format: entries separated by {@code ';'}, one per resumption point:
 * {@code <state>:<line>:<column>:<kind>:<anchor>:<statement>:<registers>}, where</p>
 * <ul>
 *   <li>{@code column} is the column of the statement or call there, 0 if unknown;</li>
 *   <li>{@code kind} is {@code S} (a statement starts), {@code H} (the head of a loop),
 *     {@code C} (a call: a caller waits here), {@code A} (a call has returned), {@code E} (an
 *     operation that may call a metamethod), {@code P} (a pause at the start of a block),
 *     {@code B} (the end of a block), {@code Z} (the end of the function) or {@code O}
 *     (another place);</li>
 *   <li>{@code anchor} says which statement, loop, call, operation or block it is, for a
 *     debugger that maps the place to another version of the code (may be empty):
 *     {@code S<pos>}, {@code H<pos>}, {@code B<pos>}, {@code Z}; a call
 *     {@code <statement pos>|<callee shape>|<n>}; an operation {@code E<result>}; a block
 *     {@code W<statement pos>#<statement shape>~<n>};</li>
 *   <li>{@code statement} is the position of the statement there ({@code Z}: the end of the
 *     function; empty if unknown);</li>
 *   <li>{@code registers} lists the registers in use, {@code <register>=<what>} separated by
 *     {@code ','}: {@code L<name>@<pos>} a local declared there (a trailing {@code *}: the
 *     register holds the local's {@code Variable}, closures share it), in the order of their
 *     declaration (a name may come twice: the later one shadows the earlier one); then the
 *     hidden values: {@code H<role>@<loop pos>} the state of a loop, {@code T<pos>#<shape>~<n>}
 *     the value of a subexpression, {@code F<pos>} a function made there, {@code N<pos>} a
 *     table being made there, {@code ?} anything else.</li>
 * </ul>
 * <p>A shape is {@code <hash>/<pos>/...}: the hash of the code printed with every local as a
 * placeholder, then the positions of their declarations.</p>
 */
public class DebugInfoBuilder {

	public static final String FIELD_NAME = "$debug";
	/** The name of the constant string field that holds the chunk name. */
	public static final String CHUNK_FIELD_NAME = "$chunk";
	/**
	 * The name of the static string field that describes the function:
	 * {@code <origin>;<vararg 0|1>;<registers>;<upvalues>;<nested functions>}: the origin
	 * {@code <pos of function keyword>|<name>} ({@code 0.0|} for a chunk), the length of the
	 * saved state's register array, the upvalues {@code <field>@<pos>} in the constructor's
	 * order, the class names of the functions defined in it; lists separated by {@code ','}.
	 */
	public static final String FUNCTION_FIELD_NAME = "$fn";
	/** The name of the static field a hot reload sets in an old version (code redirects). */
	public static final String SWAP_FIELD_NAME = "$swap";
	/** The name of the instance field that holds an old closure's new version. */
	public static final String NEXT_FIELD_NAME = "$next";

	private static final class Entry {
		final int line;
		final int column;
		final char kind;
		final String anchor;
		final String statement;
		final List<String> registers;

		Entry(int line, int column, char kind, String anchor, String statement,
				List<String> registers) {
			this.line = line;
			this.column = column;
			this.kind = kind;
			this.anchor = anchor != null ? anchor : "";
			this.statement = statement != null ? statement : "";
			this.registers = registers;
		}
	}

	private final TreeMap<Integer, Entry> entries = new TreeMap<>();

	/** The line of each resumption point, by state; also without debug hooks. */
	private final TreeMap<Integer, Integer> resumptionLines = new TreeMap<>();

	private int maxLine;

	private String function = "";

	void resumptionPoint(int state, int line, int column, char kind, String anchor,
			String statement, List<String> registers) {
		entries.put(state, new Entry(line, column, kind, anchor, statement, registers));
		maxLine = Math.max(maxLine, line);
	}

	/**
	 * The line of a resumption point, for the callers that an error passes after a resume
	 * ({@link net.sandius.rembulan.runtime.SuspendedCallers}).
	 */
	void resumptionLine(int state, int line) {
		resumptionLines.put(state, line);
	}

	boolean hasResumptionLines() {
		return !resumptionLines.isEmpty();
	}

	/**
	 * The lines of the resumption points, for the field
	 * {@value net.sandius.rembulan.runtime.SuspendedCallers#LINES_FIELD_NAME}:
	 * {@code <state>:<line>}, separated by {@code ';'}.
	 */
	String encodeResumptionLines() {
		StringBuilder sb = new StringBuilder();
		for (Map.Entry<Integer, Integer> e : resumptionLines.entrySet()) {
			if (sb.length() > 0) {
				sb.append(';');
			}
			sb.append(e.getKey()).append(':').append(e.getValue());
		}
		return sb.toString();
	}

	/** Sets the description of the function ({@value #FUNCTION_FIELD_NAME}). */
	void function(String origin, boolean vararg, int registers, List<String> upvalues,
			List<String> nested) {
		function = origin + ";" + (vararg ? 1 : 0) + ";" + registers + ";"
				+ String.join(",", upvalues) + ";" + String.join(",", nested);
	}

	String function() {
		return function;
	}

	/** The highest line of the function, for the size of its breakpoint array. */
	int maxLine() {
		return maxLine;
	}

	String encode() {
		StringBuilder sb = new StringBuilder();
		for (Map.Entry<Integer, Entry> e : entries.entrySet()) {
			if (sb.length() > 0) {
				sb.append(';');
			}
			Entry en = e.getValue();
			sb.append(e.getKey()).append(':').append(en.line).append(':').append(en.column)
					.append(':').append(en.kind).append(':').append(en.anchor).append(':')
					.append(en.statement).append(':');
			boolean first = true;
			for (String r : en.registers) {
				if (!first) {
					sb.append(',');
				}
				first = false;
				sb.append(r);
			}
		}
		return sb.toString();
	}

}
