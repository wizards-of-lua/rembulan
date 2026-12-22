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

import java.util.Collections;
import java.util.Objects;

public class TCall extends BlockTermNode {

	private final Val target;
	private final VList args;
	private final int line;
	private final int column;
	private final @Nullable Origin site;

	/**
	 * A tail call at the position of the call it replaces (see {@link Call}).
	 *
	 * @param line  the line where the call starts, or 0 for the line of its statement
	 * @param column  the column where the call starts, or 0
	 * @param site  which call of its statement this is, or {@code null}
	 */
	public TCall(Val target, VList args, int line, int column, @Nullable Origin site) {
		this.target = Objects.requireNonNull(target);
		this.args = Objects.requireNonNull(args);
		this.line = line;
		this.column = column;
		this.site = site;
	}

	public Val target() {
		return target;
	}

	public VList args() {
		return args;
	}

	public int line() {
		return line;
	}

	public int column() {
		return column;
	}

	public @Nullable Origin site() {
		return site;
	}

	@Override
	public Iterable<Label> nextLabels() {
		return Collections.emptyList();
	}

	@Override
	public void accept(IRVisitor visitor) {
		visitor.visit(this);
	}

}
