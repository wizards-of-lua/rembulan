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

package net.sandius.rembulan.compiler;

import net.sandius.rembulan.compiler.ir.AbstractVal;
import net.sandius.rembulan.compiler.ir.AbstractVar;
import net.sandius.rembulan.compiler.ir.Var;
import net.sandius.rembulan.runtime.Declaration;
import net.sandius.rembulan.runtime.Origin;
import net.sandius.rembulan.runtime.Position;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * What a function is in the source text: where it is defined, its name and, in code compiled with
 * debug hooks, what its variables and values stand for. For error messages,
 * {@code debug.getinfo} and a debugger.
 */
public final class FunctionSource {

	/** The source of a function that nothing is known about. */
	public static final FunctionSource UNKNOWN = new FunctionSource(Position.UNKNOWN, "", 0, 0, false,
			Collections.<Declaration>emptyList(), Collections.<AbstractVar, Position>emptyMap(),
			Collections.<Object, Origin>emptyMap());

	private final Position position;
	private final String name;
	private final int line;
	private final int endLine;
	private final boolean varargParameter;
	private final List<Declaration> declarations;
	private final Map<AbstractVar, Position> locals;
	private final Map<Object, Origin> origins;

	/**
	 * @param position  the position of the {@code function} keyword, {@link Position#UNKNOWN} for
	 *                  the main chunk
	 * @param name  the name it is assigned to, such as {@code M.f}; empty if none
	 * @param line  the line where it is defined (see {@link #line()})
	 * @param endLine  the line of its {@code end}, 0 for the main chunk
	 * @param varargParameter  whether its parameters end with {@code ...}
	 * @param declarations  with debug hooks: its declarations without side effects, in the order
	 *                      of the code
	 * @param locals  with debug hooks: where the locals that its variables and upvalues stand
	 *                for are declared
	 * @param origins  with debug hooks: what its values and hidden variables hold, by the
	 *                 {@link AbstractVal} or {@link Var}
	 */
	public FunctionSource(Position position, String name, int line, int endLine, boolean varargParameter,
			List<Declaration> declarations, Map<AbstractVar, Position> locals, Map<Object, Origin> origins) {
		this.position = Objects.requireNonNull(position);
		this.name = Objects.requireNonNull(name);
		this.line = line;
		this.endLine = endLine;
		this.varargParameter = varargParameter;
		this.declarations = Collections.unmodifiableList(new ArrayList<>(declarations));
		this.locals = new HashMap<>(locals);
		this.origins = new HashMap<>(origins);
	}

	/**
	 * Returns the position of the {@code function} keyword.
	 *
	 * @return  the position, {@link Position#UNKNOWN} for the main chunk
	 */
	public Position position() {
		return position;
	}

	/**
	 * Returns the name that the function is assigned to, such as {@code M.f}.
	 *
	 * @return  the name, empty if none
	 */
	public String name() {
		return name;
	}

	/**
	 * Returns the line where the function is defined, as Lua gives it ({@code linedefined}): the
	 * line of its parameter list, or of the keyword {@code function} in a function statement.
	 *
	 * @return  the line, 0 for the main chunk or if unknown
	 */
	public int line() {
		return line;
	}

	/**
	 * Returns the line of the function's {@code end}.
	 *
	 * @return  the line, 0 for the main chunk or if unknown
	 */
	public int endLine() {
		return endLine;
	}

	/**
	 * Returns whether the function's parameters end with {@code ...}: unlike
	 * {@link IRFunc#isVararg()}, also if it doesn't use them. The main chunk has them.
	 *
	 * @return  {@code true} if the parameters end with {@code ...}
	 */
	public boolean hasVarargParameter() {
		return varargParameter;
	}

	/**
	 * Returns the function's declarations without side effects, in the order of the code; empty
	 * unless compiled with debug hooks.
	 *
	 * @return  the declarations
	 */
	public List<Declaration> declarations() {
		return declarations;
	}

	/**
	 * Returns where the local that a variable or upvalue stands for is declared.
	 *
	 * @param v  the variable or upvalue
	 * @return  the position of its name, {@link Position#UNKNOWN} if unknown
	 */
	public Position positionOf(AbstractVar v) {
		Position p = locals.get(v);
		return p != null ? p : Position.UNKNOWN;
	}

	/**
	 * Returns what a value holds, such as that of a subexpression.
	 *
	 * @param v  the value
	 * @return  its origin, or {@code null} if unknown
	 */
	public @Nullable Origin originOf(AbstractVal v) {
		return origins.get(v);
	}

	/**
	 * Returns what a hidden variable holds, such as the counter of a loop.
	 *
	 * @param v  the variable
	 * @return  its origin, or {@code null} if unknown
	 */
	public @Nullable Origin originOf(Var v) {
		return origins.get(v);
	}

}
