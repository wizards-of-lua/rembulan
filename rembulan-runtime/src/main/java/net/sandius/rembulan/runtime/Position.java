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

/**
 * A position in the source text of a chunk, in the debug info of code compiled with debug hooks:
 * a line and a byte column, both counted from 1. Its string form is {@code <line>.<column>}.
 */
public final class Position implements Comparable<Position> {

	/** An unknown position, {@code 0.0}. */
	public static final Position UNKNOWN = new Position(0, 0);

	/** The end of a function, after every other position; its string form is {@code Z}. */
	public static final Position END = new Position(Integer.MAX_VALUE, Integer.MAX_VALUE);

	private final int line;
	private final int column;

	/**
	 * @param line  the line
	 * @param column  the byte column
	 */
	public Position(int line, int column) {
		this.line = line;
		this.column = column;
	}

	static Position parse(String s) {
		if (s.equals("Z")) {
			return END;
		}
		int dot = s.indexOf('.');
		return new Position(Integer.parseInt(s.substring(0, dot)), Integer.parseInt(s.substring(dot + 1)));
	}

	/**
	 * Returns the line.
	 *
	 * @return  the line
	 */
	public int line() {
		return line;
	}

	/**
	 * Returns the byte column.
	 *
	 * @return  the column
	 */
	public int column() {
		return column;
	}

	boolean isKnown() {
		return !equals(UNKNOWN);
	}

	// this position in the new text; UNKNOWN and END stay
	Position map(HotReload.Positions positions) {
		return isMapped(positions) ? of(positions.map(line, column)) : this;
	}

	// like map, before text inserted right here (Positions.mapBefore)
	Position mapBefore(HotReload.Positions positions) {
		return isMapped(positions) ? of(positions.mapBefore(line, column)) : this;
	}

	private boolean isMapped(HotReload.Positions positions) {
		return positions != HotReload.IDENTITY && isKnown() && !equals(END);
	}

	// from HotReload.position
	private static Position of(long position) {
		return new Position((int) (position >>> 32), (int) position);
	}

	@Override
	public int compareTo(Position that) {
		return line != that.line
				? Integer.compare(line, that.line)
				: Integer.compare(column, that.column);
	}

	@Override
	public boolean equals(@Nullable Object o) {
		if (this == o) return true;
		if (o == null || getClass() != o.getClass()) return false;
		Position that = (Position) o;
		return line == that.line && column == that.column;
	}

	@Override
	public int hashCode() {
		return 31 * line + column;
	}

	@Override
	public String toString() {
		return equals(END) ? "Z" : line + "." + column;
	}

}
