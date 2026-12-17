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

package net.sandius.rembulan.compiler;

import net.sandius.rembulan.parser.ast.Chunk;
import org.jspecify.annotations.Nullable;

public class IRTranslator {

	public static Module translate(Chunk chunk) {
		return translate(chunk, null);
	}

	/**
	 * Translates a chunk into IR, for code compiled with debug hooks if {@code positions} is
	 * given: the lines carry the local variables in scope
	 * ({@link net.sandius.rembulan.compiler.ir.Line#inScope()}), and the statements and calls
	 * where they are in the source.
	 *
	 * @param chunk  the chunk
	 * @param positions  the positions the parser found, for code compiled with debug hooks; or
	 *                   {@code null}
	 * @return  the module
	 */
	public static Module translate(Chunk chunk, @Nullable SourcePositions positions) {
		return translate(chunk, positions, positions != null);
	}

	/**
	 * Translates a chunk into IR. With debug hooks, the lines carry the local variables in scope
	 * ({@link net.sandius.rembulan.compiler.ir.Line#inScope()}), and the statements and calls
	 * where they are in the source; without them, only the line of each call comes from
	 * {@code positions}: as in PUC-Lua, an error in a call names the line where the called
	 * expression starts.
	 *
	 * @param chunk  the chunk
	 * @param positions  the positions the parser found, or {@code null}
	 * @param debugHooks  whether the code is compiled with debug hooks
	 * @return  the module
	 */
	public static Module translate(Chunk chunk, @Nullable SourcePositions positions, boolean debugHooks) {
		ModuleBuilder moduleBuilder = new ModuleBuilder();
		IRTranslatorTransformer translator = new IRTranslatorTransformer(moduleBuilder, positions,
				debugHooks);
		translator.transform(chunk);
		return moduleBuilder.build();
	}

}
