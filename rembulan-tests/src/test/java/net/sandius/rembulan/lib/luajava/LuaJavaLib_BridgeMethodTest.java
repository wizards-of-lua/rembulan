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

package net.sandius.rembulan.lib.luajava;

import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.Variable;
import net.sandius.rembulan.compiler.CompilerChunkLoader;
import net.sandius.rembulan.env.RuntimeEnvironments;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.lib.StandardLibrary;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * A method that overrides another with a narrower return type has a bridge method of the same
 * name and parameters; the call is the method's, not an ambiguous one. A bridge method that
 * makes a method of a non-public superclass accessible can be called.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class LuaJavaLib_BridgeMethodTest extends TestBase {

	private Object[] runWithLuaJava(String program) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).installInto(state);
		env.rawset("luajava", call(state, LuaJavaLib.loader(env), "luajava")[0]);
		LuaFunction main = CompilerChunkLoader.of(compilerSettings(), "LuaJavaBridge")
				.loadTextChunk(new Variable(env), "test", program);
		return call(state, main);
	}

	@Test
	public void test_method_with_a_bridge_method() throws Exception {
		Object[] actual = runWithLuaJava("local sb = luajava.newInstance('java.lang.StringBuilder')\n"
				+ "sb:appendCodePoint(97)\n"
				+ "sb:appendCodePoint(98)\n"
				+ "sb:reverse()\n"
				+ "return sb:toString()");

		assertThat(actual).isEqualTo(new Object[] { "ba" });
	}

	@Test
	public void test_method_of_a_non_public_superclass() throws Exception {
		Object[] actual = runWithLuaJava("local sb = luajava.newInstance('java.lang.StringBuilder')\n"
				+ "sb:setLength(3)\n"
				+ "return sb:length(), sb:charAt(1)");

		assertThat(actual).isEqualTo(new Object[] { 3L, 0L });
	}

}
