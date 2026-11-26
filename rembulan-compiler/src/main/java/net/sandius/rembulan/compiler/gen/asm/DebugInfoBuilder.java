package net.sandius.rembulan.compiler.gen.asm;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Collects the debug info of a compiled function while its code is emitted: the line of each
 * resumption point (where the function can be paused), and which registers hold the function's
 * local variables there. It is stored in the generated class as the constant string field
 * {@value #FIELD_NAME}, read by {@code net.sandius.rembulan.runtime.FunctionDebugInfo}.
 *
 * <p>Format: entries separated by {@code ';'}, one per resumption point:
 * {@code <state>:<line>[:<name>=<register>,...]}, the locals in the order of their declaration
 * (a name may come twice: the later one shadows the earlier one).</p>
 */
public class DebugInfoBuilder {

	public static final String FIELD_NAME = "$debug";
	/** The name of the constant string field that holds the chunk name. */
	public static final String CHUNK_FIELD_NAME = "$chunk";

	private final TreeMap<Integer, Integer> lines = new TreeMap<>();
	private final TreeMap<Integer, List<Map.Entry<String, Integer>>> locals = new TreeMap<>();

	void resumptionPoint(int state, int line) {
		lines.put(state, line);
		maxLine = Math.max(maxLine, line);
	}

	private int maxLine;

	/** The highest line of the function, for the size of its breakpoint array. */
	int maxLine() {
		return maxLine;
	}

	void locals(int state, List<Map.Entry<String, Integer>> registersByName) {
		if (!registersByName.isEmpty()) {
			locals.put(state, registersByName);
		}
	}

	String encode() {
		StringBuilder sb = new StringBuilder();
		for (Map.Entry<Integer, Integer> e : lines.entrySet()) {
			if (sb.length() > 0) {
				sb.append(';');
			}
			sb.append(e.getKey()).append(':').append(e.getValue());
			List<Map.Entry<String, Integer>> l = locals.get(e.getKey());
			if (l != null) {
				sb.append(':');
				boolean first = true;
				for (Map.Entry<String, Integer> v : l) {
					if (!first) {
						sb.append(',');
					}
					first = false;
					sb.append(v.getKey()).append('=').append(v.getValue());
				}
			}
		}
		return sb.toString();
	}

}
