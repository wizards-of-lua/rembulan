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

package net.sandius.rembulan.compiler;

import net.sandius.rembulan.compiler.ir.Code;
import net.sandius.rembulan.compiler.ir.UpVar;
import net.sandius.rembulan.compiler.ir.Var;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

public class IRFunc {

	private final FunctionId id;
	private final List<Var> params;
	private final boolean vararg;
	private final List<UpVar> upvals;
	private final Code code;
	// with debug hooks: how many of the last upvalues are kept for a hot reload only; the
	// declarations without side effects (HotReload.FUNCTION_FIELD_NAME)
	private final int keptUpvalues;
	private final List<String> declarations;

	public IRFunc(FunctionId id, List<Var> params, boolean vararg, List<UpVar> upvals, Code code) {
		this(id, params, vararg, upvals, code, 0, Collections.emptyList());
	}

	public IRFunc(FunctionId id, List<Var> params, boolean vararg, List<UpVar> upvals, Code code,
			int keptUpvalues, List<String> declarations) {
		this.id = Objects.requireNonNull(id);
		this.params = Objects.requireNonNull(params);
		this.vararg = vararg;
		this.upvals = Objects.requireNonNull(upvals);
		this.code = Objects.requireNonNull(code);
		this.keptUpvalues = keptUpvalues;
		this.declarations = Objects.requireNonNull(declarations);
	}

	@Override
	public boolean equals(@Nullable Object o) {
		if (this == o) return true;
		if (o == null || getClass() != o.getClass()) return false;
		IRFunc that = (IRFunc) o;
		return id.equals(that.id)
				&& params.equals(that.params)
				&& upvals.equals(that.upvals)
				&& code.equals(that.code);
	}

	@Override
	public int hashCode() {
		return Objects.hash(id, params, code);
	}

	public FunctionId id() {
		return id;
	}

	public List<Var> params() {
		return params;
	}

	public boolean isVararg() {
		return vararg;
	}

	public List<UpVar> upvals() {
		return upvals;
	}

	public Code code() {
		return code;
	}

	public int keptUpvalues() {
		return keptUpvalues;
	}

	public List<String> declarations() {
		return declarations;
	}

	public IRFunc update(Code code) {
		if (this.code.equals(code)) {
			return this;
		}
		else {
			IRFunc result = new IRFunc(id, params, vararg, upvals, code, keptUpvalues, declarations);
			result.origin = origin;
			result.line = line;
			result.endLine = endLine;
			result.varargParameter = varargParameter;
			return result;
		}
	}

	private @Nullable String origin;

	/**
	 * Where the function is defined and under which name, for error messages and (code compiled
	 * with debug hooks) a debugger that maps it to the same function in another version of the
	 * code: {@code <line>.<column>} of its {@code function} keyword ({@code 0.0} for the main
	 * chunk), {@code '|'}, and the name it is assigned to (such as {@code M.foo}; may be empty).
	 *
	 * @return  the origin, or {@code null}
	 */
	public @Nullable String origin() {
		return origin;
	}

	/**
	 * Sets the origin (see {@link #origin()}).
	 *
	 * @param origin  the origin
	 */
	public void setOrigin(String origin) {
		this.origin = Objects.requireNonNull(origin);
	}

	private int line;

	/**
	 * The line where the function is defined, as Lua gives it ({@code linedefined}): the line of
	 * its parameter list, or of the keyword {@code function} in a function statement; 0 for the
	 * main chunk.
	 *
	 * @return  the line, 0 if not known
	 */
	public int line() {
		return line;
	}

	/**
	 * Sets the line where the function is defined (see {@link #line()}).
	 *
	 * @param line  the line
	 */
	public void setLine(int line) {
		this.line = line;
	}

	private int endLine;

	/**
	 * The line of the function's {@code end}, for {@code debug.getinfo}: 0 for the main chunk.
	 *
	 * @return  the line, 0 if not known
	 */
	public int endLine() {
		return endLine;
	}

	/**
	 * Sets the line of the function's {@code end} (see {@link #endLine()}).
	 *
	 * @param endLine  the line
	 */
	public void setEndLine(int endLine) {
		this.endLine = endLine;
	}

	private boolean varargParameter;

	/**
	 * Whether the function's parameters end with {@code ...}, for {@code debug.getinfo}: unlike
	 * {@link #isVararg()}, also if it doesn't use them. The main chunk has them.
	 *
	 * @return  {@code true} if the parameters end with {@code ...}
	 */
	public boolean hasVarargParameter() {
		return varargParameter;
	}

	/**
	 * Sets whether the function's parameters end with {@code ...} (see
	 * {@link #hasVarargParameter()}).
	 *
	 * @param varargParameter  {@code true} if they do
	 */
	public void setVarargParameter(boolean varargParameter) {
		this.varargParameter = varargParameter;
	}

	// with debug hooks: the declarations without side effects (HotReload.FUNCTION_FIELD_NAME)
}
