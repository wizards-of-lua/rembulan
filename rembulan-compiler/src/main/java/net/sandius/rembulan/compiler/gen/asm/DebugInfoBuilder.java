package net.sandius.rembulan.compiler.gen.asm;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Collects the debug info of a compiled function while its code is emitted: for each resumption
 * point (where the function can be paused), its line and column, what kind of place it is, and
 * which registers hold what there. It is stored in the generated class as the static string field
 * {@value #FIELD_NAME}, read by {@code net.sandius.rembulan.runtime.DebugFrame}.
 *
 * <p>Format: entries separated by {@code ';'}, one per resumption point:
 * {@code <state>:<line>:<column>:<kind>:<anchor>:<registers>}, where</p>
 * <ul>
 *   <li>{@code column} is the column of the statement or call there, 0 if unknown (1 = the
 *     line's first byte);</li>
 *   <li>{@code kind} is {@code S} (a statement starts), {@code H} (the head of a loop),
 *     {@code C} (a call: a caller waits here), {@code A} (a call has returned) or {@code O}
 *     (another place inside a statement);</li>
 *   <li>{@code anchor} says which statement, loop or call it is, for a debugger that maps the
 *     place to another version of the code (may be empty);</li>
 *   <li>{@code registers} lists the registers in use, {@code <register>=<what>} separated by
 *     {@code ','}: {@code L<name>@<line>.<column>} a local declared there (a trailing {@code *}:
 *     the register holds the local's {@code Variable}, closures share it), others as the
 *     compiler describes them; the locals in the order of their declaration (a name may come
 *     twice: the later one shadows the earlier one).</li>
 * </ul>
 */
public class DebugInfoBuilder {

	public static final String FIELD_NAME = "$debug";
	/** The name of the constant string field that holds the chunk name. */
	public static final String CHUNK_FIELD_NAME = "$chunk";

	private static final class Entry {
		final int line;
		final int column;
		final char kind;
		final String anchor;
		final List<String> registers;

		Entry(int line, int column, char kind, String anchor, List<String> registers) {
			this.line = line;
			this.column = column;
			this.kind = kind;
			this.anchor = anchor != null ? anchor : "";
			this.registers = registers;
		}
	}

	private final TreeMap<Integer, Entry> entries = new TreeMap<>();

	private int maxLine;

	void resumptionPoint(int state, int line, int column, char kind, String anchor,
			List<String> registers) {
		entries.put(state, new Entry(line, column, kind, anchor, registers));
		maxLine = Math.max(maxLine, line);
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
					.append(':').append(en.kind).append(':').append(en.anchor).append(':');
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
