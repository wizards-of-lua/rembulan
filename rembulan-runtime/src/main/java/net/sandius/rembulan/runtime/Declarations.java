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
		private final Map<Position, Variable> byPosition = new HashMap<>();

		synchronized Variable variable(Position position) {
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

		void declared(Generation g, Position position) {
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

	// runs the declarations without side effects that the frame has passed in the new version,
	// but not in the old one; report (if any) gets the new locals declared and the fields that
	// could not be set
	static void declare(HotReload.Target t, Class<?> from, Object function, HotReload.Swap s,
			@Nullable Report report) {
		FunctionInfo fn = FunctionInfo.of(function.getClass());
		if (fn == null || fn.declarations.isEmpty()) {
			return;
		}
		DebugInfo.Point p = t.point;
		Position at = p.kind == DebugInfo.Kind.FUNCTION_END || p.statement.isKnown()
				? p.statement
				: new Position(p.line, p.column);
		// the statements of the old version that assign fields
		Set<Position> old = new HashSet<>();
		FunctionInfo oldFn = FunctionInfo.of(from);
		if (oldFn != null) {
			for (Declaration d : oldFn.declarations) {
				if (d.field != null) {
					old.add(d.statement.map(s.positions));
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
			else if (d.field != null && d.statement.compareTo(at) < 0 && !old.contains(d.statement)
					&& !setField(d, d.field, at, t, function) && report != null) {
				report.unset(new HotReload.NewField(d.field.name(), d.statement.line()));
			}
		}
	}

	// false if the block of the statement has ended before at (it may not have run), a table on
	// the way is missing, the table has a __newindex, or the value can't be made
	private static boolean setField(Declaration d, Declaration.FieldPath field, Position at,
			HotReload.Target t, Object function) {
		List<String> keys = field.keys;
		if (d.blockEnd.compareTo(at) < 0 || keys.isEmpty()) {
			return false;
		}
		Object o;
		if (field.upvalue) {
			Variable v = upvalue(field.variable, function);
			o = v != null ? v.get() : null;
		}
		else {
			o = local(field.variable, t);
			o = o instanceof Variable ? ((Variable) o).get() : o;
		}
		for (int i = 0; i < keys.size() - 1; i++) {
			o = o instanceof Table ? ((Table) o).rawget(ByteString.of(keys.get(i))) : null;
		}
		if (!(o instanceof Table)) {
			return false;
		}
		Table table = (Table) o;
		ByteString key = ByteString.of(keys.get(keys.size() - 1));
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

	// what the register of a local holds at the place of t; null if it is not in scope there
	private static @Nullable Object local(LocalInfo local, HotReload.Target t) {
		DebugInfo.Register r = t.point.registerOf(local);
		return r != null && r.index < t.registers.length ? t.registers[r.index] : null;
	}

	// the variable of an upvalue of a closure, or null
	private static @Nullable Variable upvalue(LocalInfo local, Object function) {
		FunctionInfo fn = FunctionInfo.of(function.getClass());
		if (fn == null) {
			return null;
		}
		for (FunctionInfo.Upvalue u : fn.upvalues) {
			if (u.local.equals(local)) {
				try {
					Field f = function.getClass().getDeclaredField(u.field);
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

	private static @Nullable Object value(Declaration.Value value, HotReload.Target t, Object function) {
		if (value.function != null) {
			return closure(value.function, t, function);
		}
		return value.constant != null ? value.constant : HotReload.tableFactory().newTable();
	}

	// with the variables of the frame and the upvalues of function; null if one is missing
	private static @Nullable Object closure(Position position, HotReload.Target t, Object function) {
		for (Class<?> c : FunctionInfo.nested(function.getClass())) {
			FunctionInfo fn = FunctionInfo.of(c);
			if (fn == null || !fn.position.equals(position)) {
				continue;
			}
			Object[] args = new Object[fn.upvalues.size()];
			for (int i = 0; i < args.length; i++) {
				// a local of the frame that closures share, else an upvalue of the function
				LocalInfo local = fn.upvalues.get(i).local;
				Object v = t.point.registerOf(local) != null ? local(local, t) : upvalue(local, function);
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
