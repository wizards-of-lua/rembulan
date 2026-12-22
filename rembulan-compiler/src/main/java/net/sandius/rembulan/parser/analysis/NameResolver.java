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
	 * @param keepVisible  whether every function keeps {@code _ENV} and the outer local
	 *                     variables it can see as upvalues, also those it doesn't use (debug
	 *                     hooks: a new version of it may use them)
	 * @return  the chunk with its names resolved
	 */
	public static Chunk resolveNames(Chunk chunk, boolean keepVisible) {
		Objects.requireNonNull(chunk);
		chunk = new NameResolutionTransformer(keepVisible).transform(chunk);
		chunk = new LabelResolutionTransformer().transform(chunk);
		return chunk;
	}

}
