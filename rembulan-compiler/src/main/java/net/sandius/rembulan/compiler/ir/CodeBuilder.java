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

package net.sandius.rembulan.compiler.ir;

import net.sandius.rembulan.parser.util.Util;
import net.sandius.rembulan.runtime.Origin;
import net.sandius.rembulan.runtime.Position;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

public class CodeBuilder {

	private final Map<Label, Integer> uses;
	private final Set<Label> pending;
	private final Set<Label> visited;

	private final List<BasicBlock> basicBlocks;

	private int labelIdx;

	private @Nullable Block currentBlock;
	private int currentLine;

	/** The local variables in scope, for the lines of code compiled with debug hooks; or null. */
	private @Nullable Supplier<List<Var>> scope;

	public CodeBuilder() {
		this.uses = new HashMap<>();
		this.pending = new HashSet<>();
		this.visited = new HashSet<>();

		this.basicBlocks = new ArrayList<>();

		labelIdx = 0;

		this.currentBlock = null;
		this.currentLine = 0;

		add(newLabel());
	}

	public Label newLabel() {
		return new Label(labelIdx++);
	}

	public boolean isInBlock() {
		return currentBlock != null;
	}

	private void closeCurrentBlock(BlockTermNode end) {
		if (currentBlock != null) {
			basicBlocks.add(currentBlock.toBasicBlock(end));
		}
		else {
			// No block is currently open: attempting to close unreachable code, may be ignored.
		}
		currentBlock = null;
	}

	private void appendToCurrentBlock(BodyNode node) {
		if (currentBlock != null) {
			currentBlock.add(node);
		}
		else {
			// Adding a node outside a block: this is unreachable code, don't add it.
			// This happens when an unconditional jump is not immediately followed
			// by a label.
		}
	}

	/**
	 * Makes the lines added from now on carry the local variables in scope (code compiled with
	 * debug hooks): see {@link Line#inScope()}.
	 *
	 * @param scope  supplies the local variables in scope, in the order of their declaration
	 */
	public void trackScope(Supplier<List<Var>> scope) {
		this.scope = Objects.requireNonNull(scope);
	}

	public void add(Label label) {
		add(label, false);
	}

	/**
	 * Adds the label of a loop head (a jump target that is reached again from below): in code
	 * compiled with debug hooks, its line calls the line hook, as in PUC-Lua, where a jump back
	 * starts the line again.
	 *
	 * @param label  the label
	 */
	public void addLoopHead(Label label) {
		add(label, true);
	}

	/**
	 * Like {@link #addLoopHead(Label)}; with debug hooks, the head is a place where the code can
	 * be resumed: {@code anchor} is the loop ({@link Line#anchor()}).
	 *
	 * @param label  the label
	 * @param column  the column of the loop statement
	 * @param anchor  the loop
	 */
	public void addLoopHead(Label label, int column, Origin anchor) {
		pendingColumn = column;
		pendingAnchor = Objects.requireNonNull(anchor);
		try {
			add(label, true);
		}
		finally {
			pendingColumn = 0;
			pendingAnchor = null;
		}
	}

	private int pendingColumn;
	private @Nullable Origin pendingAnchor;

	/** Code compiled with debug hooks: the statement whose blocks start now, or null. */
	private @Nullable Origin blockAnchor;
	/** How many blocks each statement has started. */
	private final Map<Origin, Integer> blockCounts = new HashMap<>();

	/**
	 * Code compiled with debug hooks: the blocks that start from now on are in the statement of
	 * this one (their lines get the anchor {@code first.at(n)}, for the n-th block), until it is
	 * set again.
	 *
	 * @param first  the first block of the statement, or {@code null}
	 */
	public void setBlockAnchor(@Nullable Origin first) {
		this.blockAnchor = first;
	}

	/**
	 * Returns the first block of the statement whose blocks start now
	 * ({@link #setBlockAnchor(Origin)}).
	 *
	 * @return  the block, or {@code null}
	 */
	public @Nullable Origin blockAnchor() {
		return blockAnchor;
	}

	/**
	 * Code compiled with debug hooks: the end of a function without a return statement, a place
	 * where a debugger may resume the code.
	 */
	public void atFunctionEnd() {
		if (scope == null || currentLine <= 0) {
			return;
		}
		pendingAnchor = Origin.FUNCTION_END;
		try {
			addLine(currentLine, false);
		}
		finally {
			pendingAnchor = null;
		}
	}

	/**
	 * Code compiled with debug hooks: the end of a block, a place where a debugger may resume
	 * the code. Doesn't change the current line.
	 *
	 * @param line  the line of the token that ends the block
	 * @param column  its column
	 */
	public void atBlockEnd(int line, int column) {
		if (scope == null || line <= 0) {
			return;
		}
		pendingColumn = column;
		pendingAnchor = Origin.blockEnd(new Position(line, column));
		try {
			add(new Line(line, Collections.unmodifiableList(new ArrayList<>(scope.get())), false,
					pendingColumn, pendingAnchor));
		}
		finally {
			pendingColumn = 0;
			pendingAnchor = null;
		}
	}

	private void add(Label label, boolean loopHead) {
		Objects.requireNonNull(label);
		pending.remove(label);

		if (!visited.add(label)) {
			throw new IllegalStateException("Label already used: " + label);
		}

		// with debug hooks, the first round of a loop goes past the line hook of its head: the
		// hook of the loop's statement came just before, the head's is for each jump back (as in
		// PUC-Lua; else a breakpoint in the loop's line would stop twice before the first round)
		Label firstRound = loopHead && scope != null && currentLine > 0 && currentBlock != null
				? newLabel()
				: null;

		if (firstRound != null) {
			useLabel(firstRound);
			closeCurrentBlock(new Jmp(firstRound));
		}
		else if (currentBlock != null) {
			closeCurrentBlock(new ToNext(label));
		}

		assert (currentBlock == null);

		currentBlock = new Block(label);
		if (currentLine > 0) {
			if (!loopHead && blockAnchor != null && pendingAnchor == null) {
				// a block inside a statement: which one, for a pause at its start
				Integer n = blockCounts.get(blockAnchor);
				int k = n != null ? n : 0;
				blockCounts.put(blockAnchor, k + 1);
				pendingAnchor = blockAnchor.at(k);
				try {
					addLine(currentLine, false);
				}
				finally {
					pendingAnchor = null;
				}
			}
			else {
				addLine(currentLine, loopHead);
			}
		}

		if (firstRound != null) {
			// a block of its own (like any block in a statement), without the head's anchor
			Origin anchor = pendingAnchor;
			int column = pendingColumn;
			pendingAnchor = null;
			pendingColumn = 0;
			try {
				add(firstRound, false);
			}
			finally {
				pendingAnchor = anchor;
				pendingColumn = column;
			}
		}
	}

	public void add(BodyNode node) {
		Objects.requireNonNull(node);

		if (node instanceof JmpNode) {
			useLabel(((JmpNode) node).jmpDest());
		}

		appendToCurrentBlock(node);
	}

	public void add(BlockTermNode node) {
		Objects.requireNonNull(node);

		if (node instanceof JmpNode) {
			useLabel(((JmpNode) node).jmpDest());
		}

		closeCurrentBlock(node);
//		currentLine = 0;
	}

	public void addBranch(Branch.Condition cond, Label dest) {
		Label next = newLabel();
		add(new Branch(cond, dest, next));
		add(next);
	}

	private void addLine(int line, boolean hook) {
		add(scope != null
				? new Line(line, Collections.unmodifiableList(new ArrayList<>(scope.get())), hook,
						pendingColumn, pendingAnchor)
				: new Line(line));
	}

	/**
	 * Code compiled with debug hooks: a statement starts, at the position of its first token.
	 * A new line calls the line hook; any statement start is a place where the code can be
	 * resumed (see {@link Line#anchor()}).
	 *
	 * @param line  the line of the statement's first token
	 * @param column  its column
	 */
	public void atStatement(int line, int column) {
		if (scope == null || line <= 0) {
			atLine(line);
			return;
		}
		pendingColumn = column;
		pendingAnchor = Origin.statement(new Position(line, column));
		try {
			boolean newLine = line != currentLine;
			currentLine = line;
			addLine(line, newLine);
		}
		finally {
			pendingColumn = 0;
			pendingAnchor = null;
		}
	}

	/**
	 * Code compiled with debug hooks: the end of a statement, where the locals in scope are used
	 * once more, so that they hold their value also while a call in the statement runs (a
	 * debugger shows them in the caller's frame). Emits no code but the line number.
	 */
	public void keepScope() {
		if (scope != null && currentLine > 0) {
			addLine(currentLine, false);
		}
	}

	public void atLine(int line) {
		if (line > 0 && line != currentLine) {
			currentLine = line;
			addLine(line, true);
		}
	}

	private int uses(Label l) {
		Objects.requireNonNull(l);
		Integer n = uses.get(l);
		return n != null ? n : 0;
	}

	private void useLabel(Label l) {
		Objects.requireNonNull(l);
		uses.put(l, uses(l) + 1);
		if (!visited.contains(l)) {
			pending.add(l);
		}
	}

	private static class Block {

		private final Label label;
		private final List<BodyNode> body;

		private Block(Label label) {
			this.label = label;
			this.body = new ArrayList<>();
		}

		public void add(BodyNode n) {
			body.add(n);
		}

		public BasicBlock toBasicBlock(BlockTermNode end) {
			return new BasicBlock(label, Collections.unmodifiableList(body), end);
		}

	}

	public Code build() {
		if (!pending.isEmpty()) {
			throw new IllegalStateException("Label(s) not defined: " + Util.iterableToString(pending, ", "));
		}
		if (currentBlock != null) {
			throw new IllegalStateException("Control reaches end of function");
		}

		return Code.of(basicBlocks);
	}

}
