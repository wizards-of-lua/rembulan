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

import net.sandius.rembulan.runtime.Origin;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

public class Call extends BodyNode {

	private final MultiVal dest;
	private final Val fn;
	private final VList args;

	private final int line;
	private final int column;
	private final @Nullable Origin site;
	private final int endLine;
	private final int endColumn;

	public Call(MultiVal dest, Val fn, VList args) {
		this(dest, fn, args, 0, null);
	}

	/**
	 * A call in the line of its statement.
	 *
	 * @param dest  the results
	 * @param fn  the function called
	 * @param args  the arguments
	 * @param column  the column where the call starts, or 0
	 * @param site  which call of its statement this is (see below), or {@code null}
	 */
	public Call(MultiVal dest, Val fn, VList args, int column, @Nullable Origin site) {
		this(dest, fn, args, 0, column, site, 0, 0);
	}

	/**
	 * @param dest  the results
	 * @param fn  the function called
	 * @param args  the arguments
	 * @param line  the line where the call starts (the first token of the expression it calls;
	 *              code compiled with debug hooks, where a debugger shows a frame that waits in
	 *              the call), or 0 for the line of its statement
	 * @param column  the column where the call starts, or 0
	 * @param site  code compiled with debug hooks: which call of its statement this is, for a
	 *              debugger that maps it to the same call in another version of the code; or
	 *              {@code null}
	 * @param endLine  the line right after the arguments (code compiled with debug hooks, where
	 *                 a debugger stops after the call has returned), or 0 if unknown
	 * @param endColumn  the column right after the arguments, or 0
	 */
	public Call(MultiVal dest, Val fn, VList args, int line, int column, @Nullable Origin site, int endLine,
			int endColumn) {
		this.dest = Objects.requireNonNull(dest);
		this.fn = Objects.requireNonNull(fn);
		this.args = Objects.requireNonNull(args);
		this.line = line;
		this.column = column;
		this.site = site;
		this.endLine = endLine;
		this.endColumn = endColumn;
	}

	/**
	 * Returns the line right after the call's arguments (where a debugger stops after the call
	 * has returned), or 0 if unknown.
	 *
	 * @return  the line, or 0
	 */
	public int endLine() {
		return endLine;
	}

	/**
	 * Returns the column right after the call's arguments, or 0 if unknown.
	 *
	 * @return  the column, or 0
	 */
	public int endColumn() {
		return endColumn;
	}

	/**
	 * Returns the line where the call starts, or 0 for the line of its statement.
	 *
	 * @return  the line, or 0
	 */
	public int line() {
		return line;
	}

	/**
	 * Returns the column where the call starts (the first token of the expression it calls), or
	 * 0 if unknown.
	 *
	 * @return  the column, or 0
	 */
	public int column() {
		return column;
	}

	/**
	 * Returns which call of its statement this is (code compiled with debug hooks), or
	 * {@code null}.
	 *
	 * @return  the call site, or {@code null}
	 */
	public @Nullable Origin site() {
		return site;
	}

	public MultiVal dest() {
		return dest;
	}

	public Val fn() {
		return fn;
	}

	public VList args() {
		return args;
	}

	@Override
	public void accept(IRVisitor visitor) {
		visitor.visit(this);
	}

}
