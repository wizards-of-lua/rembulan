/*
 * Copyright 2016 Miroslav Janíček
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

package net.sandius.rembulan.compiler.analysis;

import net.sandius.rembulan.compiler.IRFunc;
import net.sandius.rembulan.compiler.ir.*;
import org.jspecify.annotations.Nullable;

import java.util.*;

public class SlotAllocator {

	private final IRFunc fn;

	private final Map<AbstractVal, Integer> valSlots;
	private final Map<Var, Integer> varSlots;

	private @Nullable IRNode currentNode;
	/** The line of the code being allocated (0 while not known). */
	private int currentLine;
	/** For each slot, the lowest line where something is put into it (0: not known). */
	private int[] slotLines = new int[16];

	public SlotAllocator(IRFunc fn) {
		this.fn = Objects.requireNonNull(fn);
		this.valSlots = new HashMap<>();
		this.varSlots = new HashMap<>();
	}

	public static SlotAllocInfo allocateSlots(IRFunc fn) {
		SlotAllocator allocator = new SlotAllocator(fn);
		return allocator.process();
	}

	private IRNode node() {
		if (currentNode == null) {
			throw new IllegalStateException("Current node is null");
		}
		return currentNode;
	}

	private boolean hasSlot(Var v) {
		return varSlots.get(Objects.requireNonNull(v)) != null;
	}

	private boolean hasSlot(AbstractVal v) {
		return valSlots.get(Objects.requireNonNull(v)) != null;
	}

	private int slotOf(Var v) {
		Objects.requireNonNull(v);
		Integer idx = varSlots.get(v);
		if (idx == null) {
			throw new NoSuchElementException("Slot not defined for variable " + v);
		}
		else {
			return idx;
		}
	}

	private int slotOf(AbstractVal v) {
		Objects.requireNonNull(v);
		Integer idx = valSlots.get(v);
		if (idx == null) {
			throw new NoSuchElementException("Slot not defined for value " + v);
		}
		else {
			return idx;
		}
	}

	private BitSet occupiedSlots(LivenessInfo liveness, IRNode node) {
		BitSet occupied = new BitSet();

		LivenessInfo.Entry e = liveness.entry(node);

		for (Var v : e.inVar()) {
			int idx = slotOf(v);
			if (occupied.get(idx)) {
				throw new IllegalStateException("Slot " + idx + " already occupied");
			}
			if (e.outVar().contains(v)) {
				occupied.set(slotOf(v));
			}
		}
		for (AbstractVal v : e.inVal()) {
			int idx = slotOf(v);
			if (occupied.get(idx)) {
				throw new IllegalStateException("Slot " + idx + " already occupied");
			}
			if (e.outVal().contains(v)) {
				occupied.set(slotOf(v));
			}
		}
		return occupied;
	}

	private int findFreeSlot(LivenessInfo liveness, IRNode node) {
		BitSet occupied = occupiedSlots(liveness, node);

		int idx = 0;
		while (occupied.get(idx)) {
			idx++;
		}

		assert (!occupied.get(idx));

		return idx;
	}

	private void assignParamSlots(List<Var> params) {
		int idx = 0;
		for (Var v : params) {
			varSlots.put(v, idx++);
		}
	}

	private void assignSlot(Var v, LivenessInfo liveness, IRNode node) {
		if (hasSlot(v)) {
			throw new IllegalStateException("Slot already assigned for variable " + v);
		}
		varSlots.put(v, noteLine(findFreeSlot(liveness, node)));
	}

	private void assignSlot(AbstractVal v, LivenessInfo liveness, IRNode node) {
		if (hasSlot(v)) {
			throw new IllegalStateException("Slot already assigned for value " + v);
		}
		valSlots.put(v, noteLine(findFreeSlot(liveness, node)));
	}

	/** Notes the current line for the slot {@code idx} (where a function needs too many). */
	private int noteLine(int idx) {
		if (idx >= slotLines.length) {
			slotLines = Arrays.copyOf(slotLines, Math.max(idx + 1, slotLines.length * 2));
		}
		if (currentLine > 0 && (slotLines[idx] == 0 || currentLine < slotLines[idx])) {
			slotLines[idx] = currentLine;
		}
		return idx;
	}

	public SlotAllocInfo process() {
		LivenessInfo liveness = LivenessAnalyser.computeLiveness(fn);

		Set<Label> visited = new HashSet<>();
		Deque<Label> open = new ArrayDeque<>();
		open.push(fn.code().entryLabel());

		AllocatorVisitor visitor = new AllocatorVisitor(liveness);

		assignParamSlots(fn.params());

		while (!open.isEmpty()) {
			Label l = open.pop();
			if (visited.add(l)) {
				BasicBlock b = fn.code().block(l);

				assignSlots(b, visitor);

				for (Label n : b.end().nextLabels()) {
					open.push(n);
				}
			}
		}

		return new SlotAllocInfo(
				Collections.unmodifiableMap(valSlots),
				Collections.unmodifiableMap(varSlots),
				slotLines);
	}

	private void assignSlots(BasicBlock b, AllocatorVisitor visitor) {
		for (BodyNode n : b.body()) {
			if (n instanceof Line) {
				currentLine = ((Line) n).lineNumber();
			}
			currentNode = n;  // FIXME
			n.accept(visitor);
			currentNode = null;
		}
		currentNode = b.end();  // FIXME
		b.end().accept(visitor);
		currentNode = null;
	}

	private class AllocatorVisitor extends AbstractUseDefVisitor {

		private final LivenessInfo liveness;

		AllocatorVisitor(LivenessInfo liveness) {
			this.liveness = Objects.requireNonNull(liveness);
		}

		@Override
		protected void def(Val v) {
			if (hasSlot(v)) {
				throw new IllegalStateException("Value " + v + " already assigned to a slot");
			}
			assignSlot(v, liveness, node());
		}

		@Override
		protected void use(Val v) {
			if (!hasSlot(v)) {
				throw new IllegalStateException("Value " + v + " not assigned to a slot");
			}
		}

		@Override
		protected void def(PhiVal pv) {
			if (hasSlot(pv)) {
				// ok: from another branch
			}
			else {
				assignSlot(pv, liveness, node());
			}
		}

		@Override
		protected void use(PhiVal pv) {
			if (!hasSlot(pv)) {
				throw new IllegalStateException("Value " + pv + " not assigned to a slot");
			}
		}

		@Override
		protected void def(MultiVal mv) {
			// TODO
		}

		@Override
		protected void use(MultiVal mv) {
			// TODO
		}

		@Override
		protected void def(Var v) {
			if (!hasSlot(v)) {
				assignSlot(v, liveness, node());
			}
			else {
				// ok: just use it
			}
		}

		@Override
		protected void use(Var v) {
			if (!hasSlot(v)) {
				throw new IllegalStateException("No slot assigned to variable " + v);
			}
		}

		@Override
		protected void def(UpVar uv) {
			// no effect on slots
		}

		@Override
		protected void use(UpVar uv) {
			// no effect on slots
		}

	}

}
