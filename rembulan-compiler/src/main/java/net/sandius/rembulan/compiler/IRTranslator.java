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

public class IRTranslator {

	public static Module translate(Chunk chunk) {
		return translate(chunk, false);
	}

	/**
	 * Translates a chunk into IR.
	 *
	 * @param chunk  the chunk
	 * @param debugScopes  whether the lines carry the local variables in scope, for code compiled
	 *                     with debug hooks ({@link net.sandius.rembulan.compiler.ir.Line#inScope()})
	 * @return  the module
	 */
	public static Module translate(Chunk chunk, boolean debugScopes) {
		return translate(chunk, debugScopes ? new SourcePositions(
				java.util.Collections.<net.sandius.rembulan.parser.ast.SourceInfo, net.sandius.rembulan.parser.ast.SourceInfo>emptyMap(),
				java.util.Collections.<net.sandius.rembulan.parser.ast.SourceInfo, java.util.List<net.sandius.rembulan.parser.ast.SourceInfo>>emptyMap())
				: null);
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
	public static Module translate(Chunk chunk, SourcePositions positions) {
		ModuleBuilder moduleBuilder = new ModuleBuilder();
		IRTranslatorTransformer translator = new IRTranslatorTransformer(moduleBuilder, positions);
		translator.transform(chunk);
		return moduleBuilder.build();
	}

}
