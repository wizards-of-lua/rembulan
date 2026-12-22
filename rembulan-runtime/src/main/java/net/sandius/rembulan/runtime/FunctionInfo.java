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
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * The description of a function compiled with debug hooks, for a hot reload: which function of
 * its chunk it is, and what its closures and paused calls consist of. The compiler stores it in
 * the function's class as a string ({@link #encode()}), in the static field
 * {@value HotReload#FUNCTION_FIELD_NAME}.
 */
public final class FunctionInfo {

	/** An upvalue: the field of a closure that holds it, and the local it is. */
	public static final class Upvalue {
		final String field;
		final LocalInfo local;

		/**
		 * @param field  the name of the field
		 * @param local  the local of an enclosing function
		 */
		public Upvalue(String field, LocalInfo local) {
			this.field = Objects.requireNonNull(field);
			this.local = Objects.requireNonNull(local);
		}

		static Upvalue parse(String s) {
			int eq = s.indexOf('=');
			return new Upvalue(s.substring(0, eq), LocalInfo.parse(s.substring(eq + 1)));
		}

		// null if the class has none
		@Nullable Field fieldIn(Class<?> type) {
			try {
				Field f = type.getDeclaredField(field);
				f.setAccessible(true);
				return f;
			}
			catch (NoSuchFieldException ex) {
				return null;
			}
		}

		// kept for a hot reload only: the code doesn't use it
		boolean isKept() {
			return field.startsWith("$");
		}

		@Override
		public String toString() {
			return field + "=" + local;
		}
	}

	private static final int NUMBER_OF_PARTS = 6;

	final Position position;
	final String name;
	final boolean vararg;
	final int registers;
	final List<Upvalue> upvalues;
	final List<String> nested;
	final List<Declaration> declarations;

	/**
	 * @param position  the position of its {@code function} keyword, {@link Position#UNKNOWN}
	 *                  for a main chunk
	 * @param name  the name it is assigned to, such as {@code M.f}; empty if none
	 * @param vararg  whether it uses its variable arguments
	 * @param registers  the number of registers in the saved state
	 * @param upvalues  its upvalues, in the order of the constructor's parameters
	 * @param nested  the names of the classes of the functions defined in it
	 * @param declarations  its declarations without side effects, in the order of the code
	 */
	public FunctionInfo(Position position, String name, boolean vararg, int registers,
			List<Upvalue> upvalues, List<String> nested, List<Declaration> declarations) {
		this.position = Objects.requireNonNull(position);
		this.name = Objects.requireNonNull(name);
		this.vararg = vararg;
		this.registers = registers;
		this.upvalues = Collections.unmodifiableList(new ArrayList<>(upvalues));
		this.nested = Collections.unmodifiableList(new ArrayList<>(nested));
		this.declarations = Collections.unmodifiableList(new ArrayList<>(declarations));
	}

	/**
	 * Returns the string form:
	 * {@code <position>|<name>;<vararg 0|1>;<registers>;<upvalues>;<nested>;<declarations>}, the
	 * lists separated by {@code ','}. An upvalue is {@code <field>=<local>} (see
	 * {@link LocalInfo}; for a declaration, see {@link Declaration#toString()}).
	 *
	 * @return  the string form
	 */
	public String encode() {
		return position + "|" + name + ";" + (vararg ? 1 : 0) + ";" + registers + ";"
				+ join(upvalues) + ";" + join(nested) + ";" + join(declarations);
	}

	private static String join(List<?> items) {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < items.size(); i++) {
			sb.append(i > 0 ? "," : "").append(items.get(i));
		}
		return sb.toString();
	}

	static FunctionInfo parse(String s) {
		// from the end: the name may have a ';' (t["a;b"] = function ... end), the other parts
		// have none
		String[] parts = new String[NUMBER_OF_PARTS];
		int end = s.length();
		for (int i = parts.length - 1; i > 0; i--) {
			int semicolon = s.lastIndexOf(';', end - 1);
			parts[i] = s.substring(semicolon + 1, end);
			end = semicolon;
		}
		int bar = s.indexOf('|');
		List<Upvalue> upvalues = new ArrayList<>();
		for (String u : split(parts[3])) {
			upvalues.add(Upvalue.parse(u));
		}
		List<Declaration> declarations = new ArrayList<>();
		for (String d : split(parts[5])) {
			declarations.add(Declaration.parse(d));
		}
		return new FunctionInfo(Position.parse(s.substring(0, bar)), s.substring(bar + 1, end),
				parts[1].equals("1"), Integer.parseInt(parts[2]), upvalues, split(parts[4]), declarations);
	}

	private static List<String> split(String s) {
		List<String> result = new ArrayList<>();
		if (!s.isEmpty()) {
			Collections.addAll(result, s.split(","));
		}
		return result;
	}

	boolean isMainChunk() {
		return !position.isKnown();
	}

	// null: not compiled with debug hooks
	static @Nullable FunctionInfo of(Class<?> type) {
		return INFOS.get(type);
	}

	// the classes of the functions defined in a function
	static List<Class<?>> nested(Class<?> type) {
		List<Class<?>> result = new ArrayList<>();
		FunctionInfo info = of(type);
		if (info != null) {
			for (String name : info.nested) {
				try {
					result.add(Class.forName(name, false, type.getClassLoader()));
				}
				catch (ClassNotFoundException ex) {
					// not loaded: left out
				}
			}
		}
		return result;
	}

	private static final ClassValue<FunctionInfo> INFOS = new ClassValue<FunctionInfo>() {
		@Override
		protected @Nullable FunctionInfo computeValue(Class<?> type) {
			try {
				Field f = type.getField(HotReload.FUNCTION_FIELD_NAME);
				Object v = f.get(null);
				return v instanceof String ? parse((String) v) : null;
			}
			catch (NoSuchFieldException | IllegalAccessException | RuntimeException ex) {
				return null;
			}
		}
	};

}
