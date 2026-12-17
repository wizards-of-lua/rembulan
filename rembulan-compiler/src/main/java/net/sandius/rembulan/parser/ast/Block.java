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

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;

public class Block {

	private final List<BodyStatement> statements;
	private final @Nullable ReturnStatement ret;  // may be null
	private final @Nullable SourceInfo end;  // may be null

	public Block(List<BodyStatement> statements, @Nullable ReturnStatement ret) {
		this(statements, ret, null);
	}

	/**
	 * A block that knows where it ends.
	 *
	 * @param statements  the statements
	 * @param ret  the return statement, may be {@code null}
	 * @param end  the position of the token that ends the block ({@code end}, {@code else},
	 *             {@code elseif}, {@code until} or the end of the chunk), may be {@code null}
	 */
	public Block(List<BodyStatement> statements, @Nullable ReturnStatement ret, @Nullable SourceInfo end) {
		this.statements = Objects.requireNonNull(statements);
		this.ret = ret;
		this.end = end;
	}

	public List<BodyStatement> statements() {
		return statements;
	}

	public @Nullable ReturnStatement returnStatement() {
		return ret;
	}

	/**
	 * Returns the position of the token that ends the block, if the parser recorded it.
	 *
	 * @return  the position, or {@code null}
	 */
	public @Nullable SourceInfo end() {
		return end;
	}

	public Block update(List<BodyStatement> statements, @Nullable ReturnStatement ret) {
		if (this.statements.equals(statements) && Objects.equals(this.ret, ret)) {
			return this;
		}
		else {
			return new Block(statements, ret, end);
		}
	}

}
