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

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * The debug info of a function compiled with debug hooks: the places where it can be paused, and
 * what its registers hold there. The compiler stores it in the function's class as a string
 * ({@link #encode()}), in the static field {@value DebugFrame#DEBUG_FIELD_NAME}.
 */
public final class DebugInfo {

	/** The kinds of places where a function can be paused. */
	public enum Kind {
		/** a statement starts */
		STATEMENT('S'),
		/** the head of a loop */
		LOOP_HEAD('H'),
		/** a call: a caller waits here */
		CALL('C'),
		/** a call has returned */
		AFTER_CALL('A'),
		/** an operation that may call a metamethod */
		OPERATION('E'),
		/** a pause at the start of a block */
		BLOCK_START('P'),
		/** the end of a block */
		BLOCK_END('B'),
		/** the end of the function */
		FUNCTION_END('Z'),
		/** an error raised in a statement or loop head stopped there */
		ERROR('X'),
		/** another place */
		OTHER('O');

		private final char tag;

		Kind(char tag) {
			this.tag = tag;
		}

		static Kind of(char tag) {
			for (Kind k : values()) {
				if (k.tag == tag) {
					return k;
				}
			}
			throw new IllegalArgumentException("Illegal kind of place: " + tag);
		}
	}

	/** A register in use at a place, and what it holds: a local or a hidden value. */
	public static final class Register {
		final int index;
		final @Nullable LocalInfo local;
		final boolean shared;
		final @Nullable Origin origin;

		private Register(int index, @Nullable LocalInfo local, boolean shared, @Nullable Origin origin) {
			this.index = index;
			this.local = local;
			this.shared = shared;
			this.origin = origin;
		}

		/**
		 * @param index  the index in the registers of the saved state
		 * @param local  the local it holds
		 * @param shared  whether it holds the local's {@code Variable}, which closures share
		 */
		public Register(int index, LocalInfo local, boolean shared) {
			this(index, Objects.requireNonNull(local), shared, null);
		}

		/**
		 * @param index  the index in the registers of the saved state
		 * @param origin  what the hidden value it holds is, or {@code null} if unknown
		 */
		public Register(int index, @Nullable Origin origin) {
			this(index, null, false, origin);
		}

		static Register parse(String s) {
			int eq = s.indexOf('=');
			int index = Integer.parseInt(s.substring(0, eq));
			String what = s.substring(eq + 1);
			if (what.startsWith("L")) {
				boolean shared = what.endsWith("*");
				return new Register(index,
						LocalInfo.parse(what.substring(1, what.length() - (shared ? 1 : 0))), shared);
			}
			return new Register(index, what.equals("?") ? null : Origin.parse(what));
		}

		Register map(HotReload.Positions positions) {
			return new Register(index, local != null ? local.map(positions) : null, shared,
					origin != null ? origin.map(positions) : null);
		}

		private void appendTo(StringBuilder sb) {
			sb.append(index).append('=');
			if (local != null) {
				sb.append('L').append(local.name()).append('@').append(local.position()).append(shared ? "*" : "");
			}
			else {
				sb.append(origin != null ? origin.toString() : "?");
			}
		}

		@Override
		public String toString() {
			StringBuilder sb = new StringBuilder();
			appendTo(sb);
			return sb.toString();
		}
	}

	/** A place where the function can be paused (a resumption point). */
	public static final class Point {
		final int state;
		final int line;
		final int column;
		final Kind kind;
		final @Nullable Origin origin;
		final Position statement;
		final List<Register> registers;

		/**
		 * @param state  the state of the resumption point
		 * @param line  its line
		 * @param column  the column of the statement or call there, 0 if unknown
		 * @param kind  the kind of place
		 * @param origin  which statement, loop, call or block it is, for an operation its
		 *                result; {@code null} if unknown
		 * @param statement  the position of the statement there, {@link Position#END} at the end
		 *                   of the function, {@link Position#UNKNOWN} if unknown
		 * @param registers  the registers in use: those of locals in the order of their
		 *                   declaration (of two with the same name, the later one shadows the
		 *                   earlier one), then those of hidden values
		 */
		public Point(int state, int line, int column, Kind kind, @Nullable Origin origin,
				Position statement, List<Register> registers) {
			this.state = state;
			this.line = line;
			this.column = column;
			this.kind = Objects.requireNonNull(kind);
			this.origin = origin;
			this.statement = Objects.requireNonNull(statement);
			this.registers = Collections.unmodifiableList(new ArrayList<>(registers));
		}

		static Point parse(String s) {
			String[] parts = s.split(":", 7);
			Kind kind = Kind.of(parts[3].charAt(0));
			String origin = kind == Kind.OPERATION && !parts[4].isEmpty() ? parts[4].substring(1) : parts[4];
			List<Register> registers = new ArrayList<>();
			if (!parts[6].isEmpty()) {
				for (String r : parts[6].split(",")) {
					registers.add(Register.parse(r));
				}
			}
			return new Point(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
					Integer.parseInt(parts[2]), kind,
					origin.isEmpty() ? null : Origin.parse(origin),
					parts[5].isEmpty() ? Position.UNKNOWN : Position.parse(parts[5]), registers);
		}

		// the register of a local in scope, or null
		@Nullable Register registerOf(LocalInfo local) {
			for (Register r : registers) {
				if (local.equals(r.local)) {
					return r;
				}
			}
			return null;
		}

		private void appendTo(StringBuilder sb) {
			sb.append(state).append(':').append(line).append(':').append(column).append(':')
					.append(kind.tag).append(':');
			if (origin != null) {
				sb.append(kind == Kind.OPERATION ? "E" : "").append(origin);
			}
			sb.append(':').append(statement.isKnown() ? statement.toString() : "").append(':');
			for (int i = 0; i < registers.size(); i++) {
				sb.append(i > 0 ? "," : "");
				registers.get(i).appendTo(sb);
			}
		}

		@Override
		public String toString() {
			StringBuilder sb = new StringBuilder();
			appendTo(sb);
			return sb.toString();
		}
	}

	private final Map<Integer, Point> points = new TreeMap<>();

	// made when first asked: only a hot reload needs them
	private @Nullable Set<Position> locals;

	/**
	 * @param points  the places where the function can be paused
	 */
	public DebugInfo(Collection<Point> points) {
		for (Point p : points) {
			this.points.put(p.state, p);
		}
	}

	/**
	 * Returns the string form: the places, in the order of their states, separated by
	 * {@code ';'}. A place is
	 * {@code <state>:<line>:<column>:<kind>:<origin>:<statement>:<registers>}, where
	 * {@code kind} is {@code S} (a statement starts), {@code H} (the head of a loop), {@code C}
	 * (a call), {@code A} (a call has returned), {@code E} (an operation), {@code P} (the start
	 * of a block), {@code B} (its end), {@code Z} (the end of the function), {@code X} (an
	 * error) or {@code O} (another place), and the {@link Origin} comes after an {@code E} if it
	 * is that of an operation's result. The registers are separated by {@code ','}, each
	 * {@code <index>=<what>}: {@code L<local>} (a {@link LocalInfo}; a trailing {@code *}: its
	 * {@code Variable}), the {@link Origin} of a hidden value, or {@code ?}. What is unknown is
	 * empty.
	 *
	 * @return  the string form
	 */
	public String encode() {
		StringBuilder sb = new StringBuilder();
		for (Point p : points.values()) {
			sb.append(sb.length() > 0 ? ";" : "");
			p.appendTo(sb);
		}
		return sb.toString();
	}

	static DebugInfo parse(String s) {
		List<Point> points = new ArrayList<>();
		if (!s.isEmpty()) {
			for (String p : s.split(";")) {
				points.add(Point.parse(p));
			}
		}
		return new DebugInfo(points);
	}

	@Nullable Point point(int state) {
		return points.get(state);
	}

	// in the order of their states
	Collection<Point> points() {
		return points.values();
	}

	// the positions of the declarations of the function's locals
	Set<Position> locals() {
		Set<Position> result = locals;
		if (result == null) {
			result = new HashSet<>();
			for (Point p : points.values()) {
				for (Register r : p.registers) {
					if (r.local != null) {
						result.add(r.local.position());
					}
				}
			}
			locals = result;
		}
		return result;
	}

	// null: not compiled with debug hooks
	static @Nullable DebugInfo of(Class<?> type) {
		return INFOS.get(type);
	}

	private static final ClassValue<DebugInfo> INFOS = new ClassValue<DebugInfo>() {
		@Override
		protected @Nullable DebugInfo computeValue(Class<?> type) {
			try {
				Field f = type.getField(DebugFrame.DEBUG_FIELD_NAME);
				return parse((String) f.get(null));
			}
			catch (NoSuchFieldException | IllegalAccessException ex) {
				return null;
			}
		}
	};

}
