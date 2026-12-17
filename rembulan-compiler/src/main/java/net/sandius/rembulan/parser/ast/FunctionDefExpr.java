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

package net.sandius.rembulan.parser.ast;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

public class FunctionDefExpr extends Expr {

	private final Params params;
	private final Block block;
	private final int lineDefined;
	private final int endLine;

	/**
	 * Creates a function definition.
	 *
	 * @param attr  its attributes
	 * @param params  its parameters
	 * @param block  its body
	 * @param lineDefined  the line where it is defined (see {@link #lineDefined()}), 0 if not known
	 * @param endLine  the line of its {@code end}, 0 if not known
	 */
	public FunctionDefExpr(Attributes attr, Params params, Block block, int lineDefined, int endLine) {
		super(attr);
		this.params = Objects.requireNonNull(params);
		this.block = Objects.requireNonNull(block);
		this.lineDefined = lineDefined;
		this.endLine = endLine;
	}

	public Params params() {
		return params;
	}

	public Block block() {
		return block;
	}

	/**
	 * Returns the line where the function is defined, as Lua gives it ({@code linedefined}): the
	 * line of its parameter list, or of the keyword {@code function} in a function statement.
	 * Its {@link #line()} is where it starts.
	 *
	 * @return  the line, 0 if not known
	 */
	public int lineDefined() {
		return lineDefined;
	}

	/**
	 * Returns the line of the function's {@code end}.
	 *
	 * @return  the line, 0 if not known
	 */
	public int endLine() {
		return endLine;
	}

	public FunctionDefExpr update(Params params, Block block) {
		if (this.params.equals(params) && this.block.equals(block)) {
			return this;
		}
		else {
			return new FunctionDefExpr(attributes(), params, block, lineDefined, endLine);
		}
	}

	public FunctionDefExpr withAttributes(Attributes attr) {
		if (attributes().equals(attr)) return this;
		else return new FunctionDefExpr(attr, params, block, lineDefined, endLine);
	}

	public FunctionDefExpr with(Object o) {
		return this.withAttributes(attributes().with(o));
	}

	@Override
	public Expr accept(Transformer tf) {
		return tf.transform(this);
	}

	public static class Params {

		private final List<Name> names;
		private final boolean vararg;

		public Params(List<Name> names, boolean vararg) {
			this.names = Objects.requireNonNull(names);
			this.vararg = vararg;
		}

		public static Params empty() {
			return new Params(Collections.<Name>emptyList(), false);
		}

		public static Params emptyVararg() {
			return new Params(Collections.<Name>emptyList(), true);
		}

		public List<Name> names() {
			return names;
		}

		public boolean isVararg() {
			return vararg;
		}

		public Params update(List<Name> names, boolean vararg) {
			if (this.names.equals(names) && this.vararg == vararg) {
				return this;
			}
			else {
				return new Params(names, vararg);
			}
		}

	}

}
