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

package net.sandius.rembulan.compiler.ir;

import java.util.Objects;

/**
 * The initial value of a numeric {@code for} loop, as PUC-Lua 5.3's {@code OP_FORPREP}
 * prepares it: the given initial value, or zero for an integer loop whose limit lies beyond
 * the end it counts towards.
 */
public class NumLoopStart extends BodyNode {

	private final Val dest;
	private final Val init;
	private final Val limit;
	private final Val step;

	public NumLoopStart(Val dest, Val init, Val limit, Val step) {
		this.dest = Objects.requireNonNull(dest);
		this.init = Objects.requireNonNull(init);
		this.limit = Objects.requireNonNull(limit);
		this.step = Objects.requireNonNull(step);
	}

	public Val dest() {
		return dest;
	}

	public Val init() {
		return init;
	}

	public Val limit() {
		return limit;
	}

	public Val step() {
		return step;
	}

	@Override
	public void accept(IRVisitor visitor) {
		visitor.visit(this);
	}

}
