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

import org.jspecify.annotations.Nullable;

public class Var extends AbstractVar {

	private final int idx;
	private final @Nullable String name;  // may be null

	public Var(int idx) {
		this(idx, null);
	}

	public Var(int idx, @Nullable String name) {
		this.idx = idx;
		this.name = name;
	}

	/**
	 * Returns the index of this variable: variables declared later have higher indices.
	 *
	 * @return  the index
	 */
	public int idx() {
		return idx;
	}

	/**
	 * Returns the name of the Lua local variable this variable stands for, for debug info.
	 *
	 * @return  the name, or {@code null} if unknown
	 */
	public @Nullable String name() {
		return name;
	}


	@Override
	public String toString() {
		return "$" + idx;
	}

}
