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

	public Line(int lineNumber, List<Var> inScope, boolean hook) {
		this.lineNumber = Check.positive(lineNumber);
		this.inScope = Objects.requireNonNull(inScope);
		this.hook = hook;
	}

	public Line(int lineNumber) {
		this(lineNumber, Collections.<Var>emptyList(), false);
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
