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

package net.sandius.rembulan.parser.analysis;

import net.sandius.rembulan.parser.ast.Chunk;

import java.util.Objects;

public class NameResolver {

	public static Chunk resolveNames(Chunk chunk) {
		return resolveNames(chunk, false);
	}

	/**
	 * Resolves the names of a chunk.
	 *
	 * @param chunk  the chunk
	 * @param captureEnv  whether every function captures {@code _ENV} as an upvalue, also one
	 *                    that uses no global (code compiled with debug hooks: a debugger that
	 *                    swaps a function for a new version of it, which may use globals,
	 *                    takes the {@code _ENV} from the old one)
	 * @return  the chunk with its names resolved
	 */
	public static Chunk resolveNames(Chunk chunk, boolean captureEnv) {
		Objects.requireNonNull(chunk);
		chunk = new NameResolutionTransformer(captureEnv).transform(chunk);
		chunk = new LabelResolutionTransformer().transform(chunk);
		return chunk;
	}

}
