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

package net.sandius.rembulan.runtime;

import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * Finds the place of a paused frame in another version of its function.
 */
final class PlaceFinder {

	private final DebugInfo.Point place;
	private final HotReload.Positions positions;
	private final DebugInfo info;

	/**
	 * @param place  the place
	 * @param positions  maps the positions of its version to the other one
	 * @param info  the debug info of the other version
	 */
	PlaceFinder(DebugInfo.Point place, HotReload.Positions positions, DebugInfo info) {
		this.place = Objects.requireNonNull(place);
		this.positions = Objects.requireNonNull(positions);
		this.info = Objects.requireNonNull(info);
	}

	// same kind, same origin; or null. If the origin isn't there, the one whose statement starts
	// where text was inserted in front of the old statement start (the statement f(x) became
	// local r = f(x)).
	DebugInfo.@Nullable Point samePlace() {
		if (place.origin == null || place.kind == DebugInfo.Kind.OTHER) {
			return null;
		}
		DebugInfo.Point q = withOrigin(place.origin.map(positions));
		if (q == null) {
			Origin before = place.origin.mapBefore(positions);
			if (before != null) {
				q = withOrigin(before);
			}
		}
		return q;
	}

	private DebugInfo.@Nullable Point withOrigin(Origin origin) {
		for (DebugInfo.Point q : info.points()) {
			if (q.kind == place.kind && origin.equals(q.origin)) {
				return q;
			}
		}
		return null;
	}

	// same kind, at the mapped line and column; or null
	DebugInfo.@Nullable Point atPosition() {
		if (place.line <= 0 || place.column <= 0) {
			return null;
		}
		Position at = new Position(place.line, place.column).map(positions);
		for (DebugInfo.Point q : info.points()) {
			if (q.kind == place.kind && at.equals(new Position(q.line, q.column))) {
				return q;
			}
		}
		return null;
	}

	// the start of the statement: the statement at the mapped position, else one that starts
	// where text was inserted in front of it, else the first statement or block end after it,
	// else the end of the function
	DebugInfo.@Nullable Point statementStart() {
		boolean known = place.statement.isKnown();
		Position at = (known ? place.statement : new Position(place.line, 1)).map(positions);
		Position atBefore = known ? place.statement.mapBefore(positions) : null;
		DebugInfo.Point best = null;
		Position bestAt = Position.END;
		DebugInfo.Point before = null;
		DebugInfo.Point end = null;
		DebugInfo.Point last = null;
		Position lastAt = Position.UNKNOWN;
		for (DebugInfo.Point q : info.points()) {
			if (q.kind == DebugInfo.Kind.FUNCTION_END) {
				end = q;
				continue;
			}
			boolean statement = q.kind == DebugInfo.Kind.STATEMENT;
			if (!statement && q.kind != DebugInfo.Kind.BLOCK_END) {
				continue;
			}
			Position qAt = q.statement;
			if (statement && qAt.compareTo(lastAt) > 0) {
				last = q;
				lastAt = qAt;
			}
			if (statement && qAt.equals(atBefore)) {
				before = q;
			}
			if (qAt.compareTo(at) >= 0
					&& (qAt.compareTo(bestAt) < 0 || (qAt.equals(bestAt) && statement))) {
				best = q;
				bestAt = qAt;
			}
		}
		if (best != null && (bestAt.equals(at) || before == null)) {
			return best;
		}
		if (before != null) {
			return before;
		}
		return end != null ? end : last;
	}

}
