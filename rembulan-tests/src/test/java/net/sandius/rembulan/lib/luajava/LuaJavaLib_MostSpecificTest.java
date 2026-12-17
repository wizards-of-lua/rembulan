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
 * Of several methods or constructors at the same distance from the arguments, the call is the
 * most specific one's, whose parameter types are subtypes of the others' (as in Java).
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class LuaJavaLib_MostSpecificTest extends TestBase {

	private Object[] runWithLuaJava(String program) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).installInto(state);
		env.rawset("luajava", call(state, LuaJavaLib.loader(env), "luajava")[0]);
		LuaFunction main = CompilerChunkLoader.of(compilerSettings(), "LuaJavaMostSpecific")
				.loadTextChunk(new Variable(env), "test", program);
		return call(state, main);
	}

	@Test
	public void test_method_with_a_generic_bridge_method() throws Exception {
		// Date.compareTo(Date) has the bridge method compareTo(Object)
		Object[] actual = runWithLuaJava("local a = luajava.newInstance('java.util.Date', 0)\n"
				+ "local b = luajava.newInstance('java.util.Date', 1000)\n"
				+ "return a:compareTo(b), b:compareTo(a), a:compareTo(a)");

		assertThat(actual).isEqualTo(new Object[] { -1L, 1L, 0L });
	}

	@Test
	public void test_constructor() throws Exception {
		// TreeSet(SortedSet) and TreeSet(Collection)
		Object[] actual = runWithLuaJava("local a = luajava.newInstance('java.util.TreeSet')\n"
				+ "a:add('x')\n"
				+ "local b = luajava.newInstance('java.util.TreeSet', a)\n"
				+ "return b:size()");

		assertThat(actual).isEqualTo(new Object[] { 1L });
	}

}
