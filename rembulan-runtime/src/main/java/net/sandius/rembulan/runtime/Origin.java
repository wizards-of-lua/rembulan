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
 * What a place or a value in code compiled with debug hooks is in the source: a statement, the
 * n-th call of a function in a statement, the value of a subexpression, and so on. A hot reload
 * finds the same place or value in another version of the code by it: the origins are equal once
 * the positions of the old one are mapped.
 */
public final class Origin {

	/** The kinds of places and values. */
	public enum Kind {
		/** a statement starts: {@code S<position>} */
		STATEMENT("S"),
		/** the head of a loop: {@code H<position>}, that of its statement */
		LOOP("H"),
		/** the end of a block: {@code B<position>} */
		BLOCK_END("B"),
		/** the end of the function: {@code Z} */
		FUNCTION_END("Z"),
		/** a block in a statement: {@code W<position>#<shape>~<index>} */
		BLOCK("W"),
		/**
		 * a call: {@code <position>|<callee>|<index>}, the callee being its shape, for a method
		 * {@code <shape>!<name>}, for the iterator of a loop {@code for}
		 */
		CALL(""),
		/** the value of a subexpression: {@code T<position>#<shape>~<index>} */
		VALUE("T"),
		/** a function made there: {@code F<position>} */
		FUNCTION("F"),
		/** a table being made there: {@code N<position>} */
		TABLE("N"),
		/** a hidden value of a loop: {@code H<name>@<position>}, that of its statement */
		LOOP_STATE("H");

		private final String tag;

		Kind(String tag) {
			this.tag = tag;
		}
	}

	/** The end of the function. */
	public static final Origin FUNCTION_END = new Origin(Kind.FUNCTION_END, Position.END, null, "", 0);

	private static final String FOR_ITERATOR = "for";

	private final Kind kind;
	private final Position position;
	private final @Nullable Shape shape;
	private final String name;
	private final int index;

	// the string form, made when first asked: the debug info has it at many places
	private @Nullable String encoded;

	private Origin(Kind kind, Position position, @Nullable Shape shape, String name, int index) {
		this.kind = Objects.requireNonNull(kind);
		this.position = Objects.requireNonNull(position);
		this.shape = shape;
		this.name = Objects.requireNonNull(name);
		this.index = index;
	}

	/**
	 * Returns the origin of the place where a statement starts.
	 *
	 * @param position  the position of its first token
	 * @return  the origin
	 */
	public static Origin statement(Position position) {
		return new Origin(Kind.STATEMENT, position, null, "", 0);
	}

	/**
	 * Returns the origin of the head of a loop.
	 *
	 * @param position  the position of the loop's first token
	 * @return  the origin
	 */
	public static Origin loop(Position position) {
		return new Origin(Kind.LOOP, position, null, "", 0);
	}

	/**
	 * Returns the origin of the end of a block.
	 *
	 * @param position  the position of the token that ends it
	 * @return  the origin
	 */
	public static Origin blockEnd(Position position) {
		return new Origin(Kind.BLOCK_END, position, null, "", 0);
	}

	/**
	 * Returns the origin of the first block in a statement (see {@link #at(int)}).
	 *
	 * @param position  the position of the statement
	 * @param shape  the shape of the statement
	 * @return  the origin
	 */
	public static Origin block(Position position, Shape shape) {
		return new Origin(Kind.BLOCK, position, Objects.requireNonNull(shape), "", 0);
	}

	/**
	 * Returns the origin of the first call of a function in a statement (see {@link #at(int)}).
	 *
	 * @param position  the position of the statement
	 * @param callee  the shape of the function called, or of the object whose method is called
	 * @param method  the name of the method, or {@code null}
	 * @return  the origin
	 */
	public static Origin call(Position position, Shape callee, @Nullable String method) {
		return new Origin(Kind.CALL, position, Objects.requireNonNull(callee), method != null ? method : "", 0);
	}

	/**
	 * Returns the origin of the call of the iterator of a generic {@code for} loop.
	 *
	 * @param position  the position of the loop
	 * @return  the origin
	 */
	public static Origin iteratorCall(Position position) {
		return new Origin(Kind.CALL, position, null, "", 0);
	}

	/**
	 * Returns the origin of a value made for an expression or statement.
	 *
	 * @param position  the position of the expression or statement
	 * @param shape  its shape
	 * @param index  how many values were made for it before
	 * @return  the origin
	 */
	public static Origin value(Position position, Shape shape, int index) {
		return new Origin(Kind.VALUE, position, Objects.requireNonNull(shape), "", index);
	}

	/**
	 * Returns the origin of a closure.
	 *
	 * @param position  the position of the function's {@code function} keyword
	 * @return  the origin
	 */
	public static Origin function(Position position) {
		return new Origin(Kind.FUNCTION, position, null, "", 0);
	}

	/**
	 * Returns the origin of a table that a table constructor makes.
	 *
	 * @param position  the position of the constructor
	 * @return  the origin
	 */
	public static Origin table(Position position) {
		return new Origin(Kind.TABLE, position, null, "", 0);
	}

	/**
	 * Returns the origin of a hidden value of a loop.
	 *
	 * @param position  the position of the loop
	 * @param name  the name of the value, such as {@code limit}
	 * @return  the origin
	 */
	public static Origin loopState(Position position, String name) {
		return new Origin(Kind.LOOP_STATE, position, null, name, 0);
	}

	static Origin parse(String s) {
		char tag = s.charAt(0);
		if (Character.isDigit(tag)) {
			String[] parts = s.split("\\|");
			String[] callee = parts[1].split("!");
			return new Origin(Kind.CALL, Position.parse(parts[0]),
					callee[0].equals(FOR_ITERATOR) ? null : Shape.parse(callee[0]),
					callee.length > 1 ? callee[1] : "", Integer.parseInt(parts[2]));
		}
		String rest = s.substring(1);
		switch (tag) {
			case 'S': return statement(Position.parse(rest));
			case 'B': return blockEnd(Position.parse(rest));
			case 'Z': return FUNCTION_END;
			case 'F': return function(Position.parse(rest));
			case 'N': return table(Position.parse(rest));
			case 'H': {
				int at = rest.indexOf('@');
				return at < 0
						? loop(Position.parse(rest))
						: loopState(Position.parse(rest.substring(at + 1)), rest.substring(0, at));
			}
			case 'W':
			case 'T': {
				int hash = rest.indexOf('#');
				int tilde = rest.lastIndexOf('~');
				return new Origin(tag == 'W' ? Kind.BLOCK : Kind.VALUE,
						Position.parse(rest.substring(0, hash)),
						Shape.parse(rest.substring(hash + 1, tilde)), "",
						Integer.parseInt(rest.substring(tilde + 1)));
			}
			default: throw new IllegalArgumentException("Illegal origin: " + s);
		}
	}

	/**
	 * Returns what kind of place or value this is.
	 *
	 * @return  the kind
	 */
	public Kind kind() {
		return kind;
	}

	/**
	 * Returns the position: of a statement or an expression, of the statement around a block or
	 * a call, of the end of a block ({@link Position#END} for the end of the function).
	 *
	 * @return  the position
	 */
	public Position position() {
		return position;
	}

	/**
	 * Returns the origin of another block or call like this one in the same statement.
	 *
	 * @param index  how many of them come before it
	 * @return  the origin
	 */
	public Origin at(int index) {
		return new Origin(kind, position, shape, name, index);
	}

	Origin map(HotReload.Positions positions) {
		return withPosition(position.map(positions), positions);
	}

	// the place in or at the start of a statement, for the text inserted in front of the
	// statement being the start of the new one (Positions.mapBefore); null for any other origin
	@Nullable Origin mapBefore(HotReload.Positions positions) {
		switch (kind) {
			case STATEMENT:
			case LOOP:
			case BLOCK:
			case CALL:
				return withPosition(position.mapBefore(positions), positions);
			default:
				return null;
		}
	}

	private Origin withPosition(Position mapped, HotReload.Positions positions) {
		return new Origin(kind, mapped, shape != null ? shape.map(positions) : null, name, index);
	}

	@Override
	public boolean equals(@Nullable Object o) {
		if (this == o) return true;
		if (o == null || getClass() != o.getClass()) return false;
		Origin that = (Origin) o;
		return kind == that.kind
				&& position.equals(that.position)
				&& Objects.equals(shape, that.shape)
				&& name.equals(that.name)
				&& index == that.index;
	}

	@Override
	public int hashCode() {
		return 31 * (31 * position.hashCode() + Objects.hashCode(shape)) + index;
	}

	@Override
	public String toString() {
		String result = encoded;
		if (result == null) {
			result = encode();
			encoded = result;
		}
		return result;
	}

	private String encode() {
		switch (kind) {
			case FUNCTION_END: return kind.tag;
			case CALL: return position + "|" + (shape != null ? shape : FOR_ITERATOR)
					+ (name.isEmpty() ? "" : "!" + name) + "|" + index;
			case BLOCK:
			case VALUE: return kind.tag + position + "#" + shape + "~" + index;
			case LOOP_STATE: return kind.tag + name + "@" + position;
			default: return kind.tag + position;
		}
	}

}
