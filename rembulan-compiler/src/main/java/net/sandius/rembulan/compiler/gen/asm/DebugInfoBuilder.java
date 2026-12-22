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

import net.sandius.rembulan.runtime.DebugInfo;
import net.sandius.rembulan.runtime.Origin;
import net.sandius.rembulan.runtime.Position;
import net.sandius.rembulan.runtime.SuspendedCallers;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Collects the debug info of a compiled function while its code is emitted: for each resumption
 * point (where the function can be paused), its line and, in code compiled with debug hooks, what
 * is there ({@link DebugInfo}).
 */
public class DebugInfoBuilder {

	private final Map<Integer, DebugInfo.Point> points = new TreeMap<>();

	/** The line of each resumption point, by state; also without debug hooks. */
	private final Map<Integer, Integer> resumptionLines = new TreeMap<>();

	private int maxLine;

	void resumptionPoint(int state, int line, int column, DebugInfo.Kind kind, @Nullable Origin origin,
			Position statement, List<DebugInfo.Register> registers) {
		points.put(state, new DebugInfo.Point(state, line, column, kind, origin, statement, registers));
		maxLine = Math.max(maxLine, line);
	}

	/**
	 * The line of a resumption point, for the callers that an error passes after a resume
	 * ({@link SuspendedCallers}).
	 */
	void resumptionLine(int state, int line) {
		resumptionLines.put(state, line);
	}

	/** The line of each resumption point, by state. */
	Map<Integer, Integer> resumptionLines() {
		return resumptionLines;
	}

	/** The highest line of the function, for the size of its breakpoint array. */
	int maxLine() {
		return maxLine;
	}

	DebugInfo build() {
		return new DebugInfo(points.values());
	}

}
