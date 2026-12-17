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

import java.util.Objects;

public abstract class AbstractVar {

	private @Nullable String origin;

	/**
	 * Code compiled with debug hooks: where the local this variable stands for is declared
	 * ({@code <line>.<column>} of its name; for an upvalue, of the local it captures), or what
	 * a hidden variable is (such as the counter of a loop), for a debugger that carries it over
	 * to another version of the code; {@code null} if unknown.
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

}
