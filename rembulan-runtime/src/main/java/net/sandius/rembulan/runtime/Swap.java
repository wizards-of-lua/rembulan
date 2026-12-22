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

import net.sandius.rembulan.Variable;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The new version of a function and how the closures of the old one become closures of it. It is
 * in the field {@value HotReload#SWAP_FIELD_NAME} of the old version's class.
 */
final class Swap {

	// in the field of a function that is not in the new version
	private static final Object DELETED = new Object();

	private static final ClassValue<Field> SWAP_FIELD = new ClassValue<Field>() {
		@Override
		protected @Nullable Field computeValue(Class<?> type) {
			try {
				Field f = type.getField(HotReload.SWAP_FIELD_NAME);
				return Modifier.isStatic(f.getModifiers()) ? f : null;
			}
			catch (NoSuchFieldException | RuntimeException ex) {
				return null;
			}
		}
	};

	private static final ClassValue<Field> NEXT_FIELD = new ClassValue<Field>() {
		@Override
		protected @Nullable Field computeValue(Class<?> type) {
			try {
				return type.getField(HotReload.NEXT_FIELD_NAME);
			}
			catch (NoSuchFieldException | RuntimeException ex) {
				return null;
			}
		}
	};

	final Class<?> next;
	final HotReload.Positions positions;
	final Declarations.Generation generation;
	// the functions around the new version, the innermost first
	private final List<Class<?>> outer;
	private final FunctionInfo newFn;
	// per upvalue of the new version: the old version's field that holds it, or null
	private final @Nullable Field[] from;
	private final ClosureFactory factory;

	Swap(Class<?> old, Class<?> next, HotReload.Positions positions, Declarations.Generation generation,
			List<Class<?>> outer) {
		this.next = Objects.requireNonNull(next);
		this.positions = Objects.requireNonNull(positions);
		this.generation = Objects.requireNonNull(generation);
		this.outer = Objects.requireNonNull(outer);
		FunctionInfo oldFn = Objects.requireNonNull(FunctionInfo.of(old));
		this.newFn = Objects.requireNonNull(FunctionInfo.of(next));
		this.from = new Field[newFn.upvalues.size()];
		boolean[] taken = new boolean[oldFn.upvalues.size()];
		for (int i = 0; i < from.length; i++) {
			LocalInfo nl = newFn.upvalues.get(i).local;
			int match = -1;
			// the same declaration (also renamed)
			if (nl.position().isKnown()) {
				for (int j = 0; j < oldFn.upvalues.size() && match < 0; j++) {
					if (!taken[j]
							&& oldFn.upvalues.get(j).local.position().map(positions).equals(nl.position())) {
						match = j;
					}
				}
			}
			// else by name (_ENV too)
			for (int j = 0; j < oldFn.upvalues.size() && match < 0; j++) {
				if (!taken[j] && oldFn.upvalues.get(j).local.name().equals(nl.name())) {
					match = j;
				}
			}
			if (match >= 0) {
				taken[match] = true;
				from[i] = oldFn.upvalues.get(match).fieldIn(old);
			}
		}
		this.factory = new ClosureFactory(next, from.length);
	}

	// null: the function has no new version
	static @Nullable Swap of(Class<?> type) {
		Object s = get(type);
		return s instanceof Swap ? (Swap) s : null;
	}

	static boolean isDeleted(Class<?> type) {
		return get(type) == DELETED;
	}

	static boolean isSwappable(Class<?> type) {
		return SWAP_FIELD.get(type) != null;
	}

	private static @Nullable Object get(Class<?> type) {
		Field f = SWAP_FIELD.get(type);
		if (f == null) {
			return null;
		}
		try {
			return f.get(null);
		}
		catch (IllegalAccessException ex) {
			return null;
		}
	}

	static void set(Class<?> type, Swap swap) {
		put(type, swap);
	}

	static void delete(Class<?> type) {
		put(type, DELETED);
	}

	private static void put(Class<?> type, Object swap) {
		Field f = SWAP_FIELD.get(type);
		if (f == null) {
			throw new IllegalArgumentException("not compiled with debug hooks: " + type.getName());
		}
		try {
			f.set(null, swap);
		}
		catch (IllegalAccessException ex) {
			throw new IllegalStateException("hot reload: " + ex, ex);
		}
	}

	// the upvalues the new version uses and no upvalue of the old one stands for (not the kept
	// ones)
	List<HotReload.NewUpvalue> newUpvalues() {
		List<HotReload.NewUpvalue> result = new ArrayList<>();
		for (int i = 0; i < from.length; i++) {
			FunctionInfo.Upvalue u = newFn.upvalues.get(i);
			if (from[i] == null && !u.isKept() && !u.local.name().equals("_ENV")) {
				result.add(new HotReload.NewUpvalue(newFn, u.local));
			}
		}
		return result;
	}

	// the new version of a closure, made once
	Object next(Object old) {
		Field f = NEXT_FIELD.get(old.getClass());
		synchronized (HotReload.class) {
			try {
				Object n = f != null ? f.get(old) : null;
				if (n == null) {
					n = instantiate(old);
					if (f != null) {
						f.set(old, n);
					}
				}
				return n;
			}
			catch (ReflectiveOperationException ex) {
				throw new IllegalStateException("hot reload: " + ex, ex);
			}
		}
	}

	private Object instantiate(Object old) throws ReflectiveOperationException {
		Object[] args = new Object[from.length];
		for (int i = 0; i < args.length; i++) {
			Object v = from[i] != null ? from[i].get(old) : null;
			args[i] = v instanceof Variable ? v : newVariable(old, i);
		}
		return factory.newClosure(args);
	}

	// a local new in an enclosing function is the one of the call the old closure was made in
	// (NewLocals, found through the locals of that call that it has); else a new one
	private Variable newVariable(Object old, int index) throws IllegalAccessException {
		Position position = newFn.upvalues.get(index).local.position();
		if (position.isKnown()) {
			for (Class<?> c : outer) {
				DebugInfo info = DebugInfo.of(c);
				if (info != null && info.locals().contains(position)) {
					List<Variable> call = new ArrayList<>();
					for (int i = 0; i < from.length; i++) {
						Field f = from[i];
						Object v = f != null ? f.get(old) : null;
						if (v instanceof Variable
								&& info.locals().contains(newFn.upvalues.get(i).local.position())) {
							call.add((Variable) v);
						}
					}
					return generation.newLocals(call).variable(position);
				}
			}
		}
		return new Variable(null);
	}

}
