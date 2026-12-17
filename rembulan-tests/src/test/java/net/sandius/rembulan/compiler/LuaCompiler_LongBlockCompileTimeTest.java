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

package net.sandius.rembulan.compiler;

import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Variable;
import net.sandius.rembulan.impl.DefaultTable;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

import java.util.Collections;

/**
 * A long block of constant operations, as a very long chain of operators is, compiles in time
 * that grows with its length, not faster (issue #125): the constant folding replaces and removes
 * the nodes of a block all at once.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class LuaCompiler_LongBlockCompileTimeTest extends TestBase {

	/**
	 * Compiles the program with the default settings, also when the tests run with debug hooks
	 * (with them, a long chain compiles slower: issue #126), and calls it.
	 */
	private static Object[] compileAndCall(String program) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		LuaFunction main = CompilerChunkLoader.of(CompilerSettings.defaultSettings(), "LongBlockTest")
				.loadTextChunk(new Variable(new DefaultTable()), "block", program);
		return call(state, main);
	}

	@Test(timeout = 30000)
	public void test_a_long_block_of_constant_operations() throws Exception {
		// one block of 100000 additions, each folded to a constant that is then removed
		String program = String.join("", Collections.nCopies(100000, "do local a = 1 + 1 end\n")) + "return 1";
		assertThat(compileAndCall(program)).containsExactly(1L);
	}

}
