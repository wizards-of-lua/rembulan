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

import java.util.Collections;
import java.util.List;
import java.util.Objects;

import net.sandius.rembulan.util.Check;

/**
 * The start of the code of a source line.
 *
 * <p>In code compiled with debug hooks, a line may call the line hook ({@link #hook()}: at the
 * start of a new line and at the head of a loop, not at every basic block), and it uses the
 * local variables in scope ({@link #inScope()}), so that they keep their value until the end of
 * their scope and a debugger can show them. That use emits no code.</p>
 */
public class Line extends BodyNode {

	private final int lineNumber;
	private final List<Var> inScope;
	private final boolean hook;
	private final int column;
	private final String anchor;

	/**
	 * @param lineNumber  the line
	 * @param inScope  the local variables in scope (code compiled with debug hooks)
	 * @param hook  whether the line hook is called here
	 * @param column  the column of the statement that starts here, or 0
	 * @param anchor  code compiled with debug hooks: the statement that starts here
	 *                ({@code S<line>.<column>} of its first token) or the loop whose head this
	 *                is ({@code H<line>.<column>}), where the code can be resumed; or
	 *                {@code null}
	 */
	public Line(int lineNumber, List<Var> inScope, boolean hook, int column, String anchor) {
		this.lineNumber = Check.positive(lineNumber);
		this.inScope = Objects.requireNonNull(inScope);
		this.hook = hook;
		this.column = column;
		this.anchor = anchor;
	}

	public Line(int lineNumber, List<Var> inScope, boolean hook) {
		this(lineNumber, inScope, hook, 0, null);
	}

	public Line(int lineNumber) {
		this(lineNumber, Collections.<Var>emptyList(), false);
	}

	/**
	 * Returns the column of the statement that starts here (1 = the first byte of the line), or
	 * 0 if none does or it is unknown.
	 *
	 * @return  the column, or 0
	 */
	public int column() {
		return column;
	}

	/**
	 * Code compiled with debug hooks: the statement that starts here or the loop whose head this
	 * is, where the code can be resumed (a debugger moves a paused frame there); {@code null} if
	 * this line is neither.
	 *
	 * @return  {@code S<line>.<column>} or {@code H<line>.<column>} of the statement's first
	 *          token, or {@code null}
	 */
	public String anchor() {
		return anchor;
	}

	public int lineNumber() {
		return lineNumber;
	}

	/**
	 * Returns the local variables in scope at the start of this line, in the order of their
	 * declaration; empty unless compiled with debug hooks.
	 *
	 * @return  the local variables in scope
	 */
	public List<Var> inScope() {
		return inScope;
	}

	/**
	 * Returns whether code compiled with debug hooks calls the line hook here.
	 *
	 * @return  {@code true} at the start of a new line or at a loop head
	 */
	public boolean hook() {
		return hook;
	}

	@Override
	public void accept(IRVisitor visitor) {
		visitor.visit(this);
	}

}
