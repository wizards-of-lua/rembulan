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

public class ToNumber extends BodyNode {

	private final Val dest;
	private final Val src;

	private final String desc;
	private final boolean floatOfString;

	public ToNumber(Val dest, Val src, String desc, boolean floatOfString) {
		this.dest = Objects.requireNonNull(dest);
		this.src = Objects.requireNonNull(src);
		this.desc = Objects.requireNonNull(desc);
		this.floatOfString = floatOfString;
	}

	public Val dest() {
		return dest;
	}

	public Val src() {
		return src;
	}

	public String desc() {
		return desc;
	}

	/**
	 * Whether a string gives a float, as the start and the step of a numeric {@code for} loop.
	 */
	public boolean floatOfString() {
		return floatOfString;
	}

	@Override
	public void accept(IRVisitor visitor) {
		visitor.visit(this);
	}

}
