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

import java.util.Objects;

public class Call extends BodyNode {

	private final MultiVal dest;
	private final Val fn;
	private final VList args;

	private final int column;
	private final String site;

	public Call(MultiVal dest, Val fn, VList args) {
		this(dest, fn, args, 0, null);
	}

	/**
	 * @param dest  the results
	 * @param fn  the function called
	 * @param args  the arguments
	 * @param column  the column of the call (its arguments' first token), or 0
	 * @param site  code compiled with debug hooks: which call of its statement this is, for a
	 *              debugger that maps it to the same call in another version of the code; or
	 *              {@code null}
	 */
	public Call(MultiVal dest, Val fn, VList args, int column, String site) {
		this.dest = Objects.requireNonNull(dest);
		this.fn = Objects.requireNonNull(fn);
		this.args = Objects.requireNonNull(args);
		this.column = column;
		this.site = site;
	}

	/**
	 * Returns the column of the call (the first token of its arguments), or 0 if unknown.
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
	public String site() {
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
