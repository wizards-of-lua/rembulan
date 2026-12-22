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
import net.sandius.rembulan.Metatables;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.Variable;
import net.sandius.rembulan.exec.Continuation;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The declarations without side effects that a hot reload runs in a frame that it moves past
 * them ({@link HotReload#rebuild(Continuation)}), and the variables of the locals new in a swap,
 * which the closures made in a call share with its frame.
 */
final class Declarations {

	private Declarations() {
		// not to be instantiated
	}

	// the new locals of a swap: those reported, and the variables of each call, by the
	// variables of the call's other locals
	static final class Generation {
		final List<HotReload.NewUpvalue> newUpvalues = new ArrayList<>();
		private final Map<Variable, NewLocals> calls = new WeakHashMap<>();

		// those of any of the variables, shared by all of them from then on; else new ones
		synchronized NewLocals newLocals(List<Variable> call) {
			NewLocals result = null;
			for (Variable v : call) {
				NewLocals n = calls.get(v);
				if (n != null) {
					result = n;
				}
			}
			if (result == null) {
				result = new NewLocals();
			}
			for (Variable v : call) {
				calls.put(v, result);
			}
			return result;
		}
	}

	// the variables of the locals new in a swap, for one call of the function that declares
	// them: shared by the frame a rebuild moves and the closures made in the call
	static final class NewLocals {
		private final Map<String, Variable> byPosition = new HashMap<>();

		synchronized Variable variable(String position) {
			Variable v = byPosition.get(position);
			if (v == null) {
				v = new Variable(null);
				byPosition.put(position, v);
			}
			return v;
		}
	}

	// what a rebuild declared, and the fields it could not set (each once, also if it moved a
	// frame twice)
	static final class Report {
		final List<HotReload.NewUpvalue> declared = new ArrayList<>();
		final List<HotReload.NewField> unsetFields = new ArrayList<>();

		void declared(Generation g, String position) {
			for (HotReload.NewUpvalue u : g.newUpvalues) {
				if (u.position.equals(position) && !declared.contains(u)) {
					declared.add(u);
				}
			}
		}

		void unset(HotReload.NewField field) {
			for (HotReload.NewField f : unsetFields) {
				if (f.name.equals(field.name) && f.line == field.line) {
					return;
				}
			}
			unsetFields.add(field);
		}
	}

	// a declaration without side effects (HotReload.FUNCTION_FIELD_NAME)
	static final class Declaration {
		// the position of the local it declares, or null: it assigns a field
		final @Nullable String local;
		final String statement;
		final String blockEnd;
		// L<name>@<pos> or U<name>@<pos>, and the keys from it to the field
		final String variable;
		final List<String> keys = new ArrayList<>();
		final String value;

		Declaration(String encoded) {
			if (encoded.startsWith("L")) {
				int colon = encoded.indexOf(':');
				local = encoded.substring(1, colon);
				statement = "";
				blockEnd = "";
				variable = "";
				value = encoded.substring(colon + 1);
			}
			else {
				String[] parts = encoded.substring(1).split(":", 4);
				local = null;
				statement = parts[0];
				blockEnd = parts[1];
				String[] path = parts[2].split("/");
				variable = path[0];
				keys.addAll(Arrays.asList(path).subList(1, path.length));
				value = parts[3];
			}
		}

		// as M.f; a global's is its key
		String fieldName() {
			String name = variable.substring(1, variable.lastIndexOf('@'));
			return (name.equals("_ENV") ? "" : name + ".") + String.join(".", keys);
		}
	}

	// the positions of the locals of a function compiled with debug hooks
	static final ClassValue<Set<String>> LOCALS = new ClassValue<Set<String>>() {
		@Override
		protected Set<String> computeValue(Class<?> type) {
			Set<String> result = new HashSet<>();
			DebugFrame.Info info = DebugFrame.info(type);
			if (info != null) {
				for (DebugFrame.Point p : info.points.values()) {
					for (String what : p.registers.values()) {
						if (what.startsWith("L")) {
							result.add(HotReload.Local.parse(what, 0).position);
						}
					}
				}
			}
			return result;
		}
	};

	// runs the declarations without side effects that the frame has passed in the new version,
	// but not in the old one; report (if any) gets the new locals declared and the fields that
	// could not be set
	static void declare(HotReload.Target t, Class<?> from, Object function, HotReload.Swap s,
			@Nullable Report report) {
		HotReload.Fn fn = HotReload.fn(function.getClass());
		if (fn == null || fn.declarations.isEmpty()) {
			return;
		}
		DebugFrame.Point p = t.point;
		long at = Long.MAX_VALUE;
		if (p.kind != 'Z') {
			at = !p.statement.isEmpty() ? HotReload.parsePosition(p.statement)
					: HotReload.position(p.line, p.column);
		}
		// the statements of the old version that assign fields
		Set<String> old = new HashSet<>();
		HotReload.Fn oldFn = HotReload.fn(from);
		if (oldFn != null) {
			for (Declaration d : oldFn.declarations) {
				if (d.local == null) {
					old.add(HotReload.mapPosition(d.statement, s.positions));
				}
			}
		}
		for (Declaration d : fn.declarations) {
			if (d.local != null) {
				Integer r = t.newLocals.get(d.local);
				Object v = r != null ? value(d.value, t, function) : null;
				if (r != null && v != null) {
					Object reg = t.registers[r];
					if (reg instanceof Variable) {
						((Variable) reg).set(v);
					}
					else {
						t.registers[r] = v;
					}
					if (report != null) {
						report.declared(s.generation, d.local);
					}
				}
			}
			else if (HotReload.parsePosition(d.statement) < at && !old.contains(d.statement)
					&& !setField(d, at, t, function) && report != null) {
				int dot = d.statement.indexOf('.');
				report.unset(new HotReload.NewField(d.fieldName(),
						Integer.parseInt(d.statement.substring(0, dot))));
			}
		}
	}

	// false if the block of the statement has ended before at (it may not have run), a table on
	// the way is missing, the table has a __newindex, or the value can't be made
	private static boolean setField(Declaration d, long at, HotReload.Target t, Object function) {
		if (HotReload.parsePosition(d.blockEnd) < at || d.keys.isEmpty()) {
			return false;
		}
		String name = d.variable.substring(1);
		Object o;
		if (d.variable.startsWith("L")) {
			Integer r = register(name, t);
			o = r != null ? t.registers[r] : null;
			o = o instanceof Variable ? ((Variable) o).get() : o;
		}
		else {
			Variable v = upvalue(name, function);
			o = v != null ? v.get() : null;
		}
		for (int i = 0; i < d.keys.size() - 1; i++) {
			o = o instanceof Table ? ((Table) o).rawget(ByteString.of(d.keys.get(i))) : null;
		}
		if (!(o instanceof Table)) {
			return false;
		}
		Table table = (Table) o;
		ByteString key = ByteString.of(d.keys.get(d.keys.size() - 1));
		if (table.rawget(key) != null) {
			return true; // the code has set it
		}
		Table mt = table.getMetatable();
		if (mt != null && mt.rawget(Metatables.MT_NEWINDEX) != null) {
			return false;
		}
		Object v = value(d.value, t, function);
		if (v == null) {
			return false;
		}
		table.rawset(key, v);
		return true;
	}

	// the register of the local <name>@<pos> at the place of t
	private static @Nullable Integer register(String nameAndPosition, HotReload.Target t) {
		String spec = "L" + nameAndPosition;
		for (Map.Entry<Integer, String> e : t.point.registers.entrySet()) {
			if ((e.getValue().equals(spec) || e.getValue().equals(spec + "*"))
					&& e.getKey() < t.registers.length) {
				return e.getKey();
			}
		}
		return null;
	}

	// the variable of the upvalue <name>@<pos> of a closure
	private static @Nullable Variable upvalue(String nameAndPosition, Object function) {
		HotReload.Fn fn = HotReload.fn(function.getClass());
		if (fn == null) {
			return null;
		}
		for (String[] u : fn.upvalues) {
			if ((u[1] + "@" + u[2]).equals(nameAndPosition)) {
				try {
					Field f = function.getClass().getDeclaredField(u[0]);
					f.setAccessible(true);
					Object v = f.get(function);
					return v instanceof Variable ? (Variable) v : null;
				}
				catch (ReflectiveOperationException ex) {
					return null;
				}
			}
		}
		return null;
	}

	private static @Nullable Object value(String value, HotReload.Target t, Object function) {
		String v = value.substring(1);
		switch (value.charAt(0)) {
			case 'f': return closure(v, t, function);
			case 'b': return v.equals("1");
			case 'i': return Long.parseLong(v);
			case 'd': return Double.longBitsToDouble(Long.parseUnsignedLong(v, 16));
			case 's': {
				byte[] bytes = new byte[v.length() / 2];
				for (int i = 0; i < bytes.length; i++) {
					bytes[i] = (byte) Integer.parseInt(v.substring(2 * i, 2 * i + 2), 16);
				}
				return ByteString.copyOf(bytes);
			}
			case 't': return HotReload.tableFactory().newTable();
			default: return null;
		}
	}

	// with the variables of the frame and the upvalues of function; null if one is missing
	private static @Nullable Object closure(String position, HotReload.Target t, Object function) {
		for (Class<?> c : HotReload.nested(function.getClass())) {
			HotReload.Fn fn = HotReload.fn(c);
			if (fn == null || !fn.position.equals(position)) {
				continue;
			}
			Object[] args = new Object[fn.upvalues.size()];
			for (int i = 0; i < args.length; i++) {
				// a local of the frame that closures share, else an upvalue of the function
				String nameAndPosition = fn.upvalues.get(i)[1] + "@" + fn.upvalues.get(i)[2];
				Integer r = register(nameAndPosition, t);
				Object v = r != null ? t.registers[r] : upvalue(nameAndPosition, function);
				if (!(v instanceof Variable)) {
					return null;
				}
				args[i] = v;
			}
			try {
				if (args.length == 0) {
					for (Field f : c.getDeclaredFields()) {
						if (Modifier.isStatic(f.getModifiers()) && f.getType() == c) {
							f.setAccessible(true);
							return f.get(null);
						}
					}
				}
				for (Constructor<?> ctor : c.getDeclaredConstructors()) {
					if (ctor.getParameterTypes().length == args.length) {
						ctor.setAccessible(true);
						return ctor.newInstance(args);
					}
				}
			}
			catch (ReflectiveOperationException ex) {
				return null;
			}
			return null;
		}
		return null;
	}

}
