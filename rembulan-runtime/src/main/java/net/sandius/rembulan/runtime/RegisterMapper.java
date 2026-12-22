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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Makes the registers of a paused frame that goes on at another place, also in another version of
 * its function: the locals and hidden values it has there too keep their values.
 */
final class RegisterMapper {

	private final @Nullable Object[] old;
	private final @Nullable FunctionInfo oldFn;
	private final DebugInfo.Point place;
	private final @Nullable FunctionInfo newFn;

	// what the old registers hold, in the positions of the new version
	private final List<DebugInfo.Register> oldLocals = new ArrayList<>();
	private final Map<Origin, Integer> oldHidden = new HashMap<>();

	// the variables of the old locals that closures share in both versions
	private final List<Variable> shared = new ArrayList<>();
	private final Map<Position, Integer> newLocals = new HashMap<>();

	/**
	 * @param from  the place of the frame
	 * @param old  its registers there
	 * @param oldFn  its function
	 * @param place  the place where it goes on
	 * @param newFn  the function there
	 * @param positions  maps the positions of the old version to the new one
	 */
	RegisterMapper(DebugInfo.Point from, @Nullable Object @Nullable [] old, @Nullable FunctionInfo oldFn,
			DebugInfo.Point place, @Nullable FunctionInfo newFn, HotReload.Positions positions) {
		this.old = old != null ? old : new Object[0];
		this.oldFn = oldFn;
		this.place = Objects.requireNonNull(place);
		this.newFn = newFn;
		for (DebugInfo.Register r : from.registers) {
			DebugInfo.Register mapped = r.map(positions);
			if (mapped.local != null) {
				oldLocals.add(mapped);
			}
			else if (mapped.origin != null) {
				oldHidden.put(mapped.origin, mapped.index);
			}
		}
	}

	// the registers of the locals new at the place, by the positions of their declarations
	Map<Position, Integer> newLocals() {
		return newLocals;
	}

	// in a swap (generation), a new local that closures share gets the variable of the call
	// (NewLocals)
	@Nullable Object[] map(Declarations.@Nullable Generation generation) {
		@Nullable Object[] regs = newRegisters();
		mapLocals(regs);
		mapHidden(regs);
		if (generation != null && !newLocals.isEmpty()) {
			Declarations.NewLocals nls = generation.newLocals(shared);
			for (Map.Entry<Position, Integer> e : newLocals.entrySet()) {
				if (regs[e.getValue()] instanceof Variable) {
					regs[e.getValue()] = nls.variable(e.getKey());
				}
			}
		}
		return regs;
	}

	// with the varargs, if any
	private @Nullable Object[] newRegisters() {
		int size = newFn != null ? newFn.registers : 0;
		for (DebugInfo.Register r : place.registers) {
			size = Math.max(size, r.index + 1);
		}
		@Nullable Object[] regs = new Object[size];
		if (newFn != null && newFn.vararg && size > 0) {
			regs[0] = oldFn != null && oldFn.vararg && old.length > 0 && old[0] instanceof Object[]
					? old[0] : new Object[0];
		}
		return regs;
	}

	private void mapLocals(@Nullable Object[] regs) {
		Set<Position> newPositions = new HashSet<>();
		for (DebugInfo.Register r : place.registers) {
			if (r.local != null) {
				newPositions.add(r.local.position());
			}
		}
		// a position that two old locals map to (one edit replaced both) tells no rename
		Set<Position> mappedTo = new HashSet<>();
		Set<Position> ambiguous = new HashSet<>();
		for (DebugInfo.Register r : oldLocals) {
			Position at = Objects.requireNonNull(r.local).position();
			if (!mappedTo.add(at)) {
				ambiguous.add(at);
			}
		}

		Set<DebugInfo.Register> used = new HashSet<>();
		for (DebugInfo.Register r : place.registers) {
			if (r.local == null) {
				continue;
			}
			Position position = r.local.position();
			DebugInfo.Register from = null;
			// the same declaration (also renamed)
			if (position.isKnown() && !ambiguous.contains(position)) {
				for (DebugInfo.Register o : oldLocals) {
					if (!used.contains(o) && Objects.requireNonNull(o.local).position().equals(position)) {
						from = o;
					}
				}
			}
			// else by name: an old local not declared at a new one's place, the innermost
			if (from == null) {
				for (DebugInfo.Register o : oldLocals) {
					LocalInfo ol = Objects.requireNonNull(o.local);
					if (!used.contains(o) && ol.name().equals(r.local.name())
							&& (!ol.position().isKnown() || !newPositions.contains(ol.position())
									|| ambiguous.contains(ol.position()))) {
						from = o;
					}
				}
			}
			if (from != null) {
				used.add(from);
			}
			else if (position.isKnown()) {
				newLocals.put(position, r.index);
			}
			setLocal(regs, r, from);
		}
	}

	// a register that closures share holds the variable of the local, else its value
	private void setLocal(@Nullable Object[] regs, DebugInfo.Register r, DebugInfo.@Nullable Register from) {
		Object value = from != null && from.index < old.length ? old[from.index] : null;
		Variable variable = from != null && from.shared && value instanceof Variable ? (Variable) value : null;
		if (r.shared) {
			if (variable != null) {
				shared.add(variable);
			}
			regs[r.index] = variable != null ? variable : new Variable(value);
		}
		else {
			regs[r.index] = variable != null ? variable.get() : value;
		}
	}

	private void mapHidden(@Nullable Object[] regs) {
		for (DebugInfo.Register r : place.registers) {
			if (r.origin == null) {
				continue;
			}
			Integer from = oldHidden.get(r.origin);
			if (from != null && from < old.length) {
				regs[r.index] = old[from];
			}
			else if (r.origin.kind() == Origin.Kind.TABLE) {
				// a table constructor new around the place: an empty table, never nil
				regs[r.index] = HotReload.tableFactory().newTable();
			}
		}
	}

}
