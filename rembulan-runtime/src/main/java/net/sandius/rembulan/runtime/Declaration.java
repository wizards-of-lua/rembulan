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

import net.sandius.rembulan.ByteString;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * A declaration without side effects in a function compiled with debug hooks: a hot reload runs
 * it in a paused call that has passed it ({@link HotReload#rebuild}). It gives a value to a local
 * where it is declared, or assigns one to a field.
 */
public final class Declaration {

	/** The value: a function, a constant or an empty table. */
	public static final class Value {

		/** An empty table. */
		public static final Value EMPTY_TABLE = new Value(null, null);

		// where the function is defined, else a Boolean, Long, Double or ByteString
		final @Nullable Position function;
		final @Nullable Object constant;

		private Value(@Nullable Position function, @Nullable Object constant) {
			this.function = function;
			this.constant = constant;
		}

		/**
		 * Returns a function as a value.
		 *
		 * @param position  the position of its {@code function} keyword
		 * @return  the value
		 */
		public static Value function(Position position) {
			return new Value(Objects.requireNonNull(position), null);
		}

		/**
		 * Returns a constant as a value.
		 *
		 * @param constant  a {@code Boolean}, {@code Long}, {@code Double} or {@code ByteString}
		 * @return  the value
		 */
		public static Value constant(Object constant) {
			return new Value(null, Objects.requireNonNull(constant));
		}

		static Value parse(String s) {
			String v = s.substring(1);
			switch (s.charAt(0)) {
				case 'f': return function(Position.parse(v));
				case 'b': return constant(v.equals("1"));
				case 'i': return constant(Long.parseLong(v));
				case 'd': return constant(Double.longBitsToDouble(Long.parseUnsignedLong(v, 16)));
				case 's': {
					byte[] bytes = new byte[v.length() / 2];
					for (int i = 0; i < bytes.length; i++) {
						bytes[i] = (byte) Integer.parseInt(v.substring(2 * i, 2 * i + 2), 16);
					}
					return constant(ByteString.copyOf(bytes));
				}
				case 't': return EMPTY_TABLE;
				default: throw new IllegalArgumentException("Illegal value: " + s);
			}
		}

		@Override
		public String toString() {
			if (function != null) {
				return "f" + function;
			}
			else if (constant == null) {
				return "t";
			}
			else if (constant instanceof Boolean) {
				return (Boolean) constant ? "b1" : "b0";
			}
			else if (constant instanceof Long) {
				return "i" + constant;
			}
			else if (constant instanceof Double) {
				return "d" + Long.toHexString(Double.doubleToRawLongBits((Double) constant));
			}
			else {
				StringBuilder sb = new StringBuilder("s");
				for (byte b : ((ByteString) constant).getBytes()) {
					sb.append(Character.forDigit((b >> 4) & 0xf, 16)).append(Character.forDigit(b & 0xf, 16));
				}
				return sb.toString();
			}
		}
	}

	/** A field: the variable that its table is found in, and the keys from it to the field. */
	public static final class FieldPath {
		final LocalInfo variable;
		final boolean upvalue;
		final List<String> keys;

		/**
		 * @param variable  the variable
		 * @param upvalue  whether it is an upvalue of the function, else a local of it
		 * @param keys  the keys, all of them names
		 */
		public FieldPath(LocalInfo variable, boolean upvalue, List<String> keys) {
			this.variable = Objects.requireNonNull(variable);
			this.upvalue = upvalue;
			this.keys = Collections.unmodifiableList(new ArrayList<>(keys));
		}

		static FieldPath parse(String s) {
			String[] path = s.split("/");
			return new FieldPath(LocalInfo.parse(path[0].substring(1)), path[0].startsWith("U"),
					Arrays.asList(path).subList(1, path.length));
		}

		// as M.f; a global's is its key
		String name() {
			return (variable.name().equals("_ENV") ? "" : variable.name() + ".") + String.join(".", keys);
		}

		@Override
		public String toString() {
			return (upvalue ? "U" : "L") + variable + "/" + String.join("/", keys);
		}
	}

	// of a local: its position; else the field
	final @Nullable Position local;
	final @Nullable FieldPath field;
	final Position statement;
	final Position blockEnd;
	final Value value;

	private Declaration(@Nullable Position local, @Nullable FieldPath field, Position statement,
			Position blockEnd, Value value) {
		this.local = local;
		this.field = field;
		this.statement = Objects.requireNonNull(statement);
		this.blockEnd = Objects.requireNonNull(blockEnd);
		this.value = Objects.requireNonNull(value);
	}

	/**
	 * Returns the declaration of a local variable.
	 *
	 * @param position  the position of its name in the declaration
	 * @param value  its value
	 * @return  the declaration
	 */
	public static Declaration ofLocal(Position position, Value value) {
		return new Declaration(Objects.requireNonNull(position), null, Position.UNKNOWN,
				Position.UNKNOWN, value);
	}

	/**
	 * Returns the declaration of a field by a statement that assigns a value to it.
	 *
	 * @param statement  the position of the statement
	 * @param blockEnd  where the block of the statement ends, {@link Position#END} if with the
	 *                  function
	 * @param field  the field
	 * @param value  the value
	 * @return  the declaration
	 */
	public static Declaration ofField(Position statement, Position blockEnd, FieldPath field, Value value) {
		return new Declaration(null, Objects.requireNonNull(field), statement, blockEnd, value);
	}

	static Declaration parse(String s) {
		String rest = s.substring(1);
		if (s.startsWith("L")) {
			int colon = rest.indexOf(':');
			return ofLocal(Position.parse(rest.substring(0, colon)), Value.parse(rest.substring(colon + 1)));
		}
		String[] parts = rest.split(":", 4);
		return ofField(Position.parse(parts[0]), Position.parse(parts[1]), FieldPath.parse(parts[2]),
				Value.parse(parts[3]));
	}

	/**
	 * Returns the string form: {@code L<position>:<value>} for a local,
	 * {@code A<statement>:<block end>:<variable>/<key>...:<value>} for a field, where the
	 * variable is {@code L<local>} or {@code U<local>} (an upvalue; see {@link LocalInfo}). A
	 * value is {@code f<position>} (a function), {@code b0}, {@code b1}, {@code i<integer>},
	 * {@code d<hex of the float's bits>}, {@code s<hex of the bytes>} or {@code t} (an empty
	 * table).
	 *
	 * @return  the string form
	 */
	@Override
	public String toString() {
		return field == null
				? "L" + local + ":" + value
				: "A" + statement + ":" + blockEnd + ":" + field + ":" + value;
	}

}
