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
 * A Lua boolean or number matches a primitive parameter before a parameter of a reference type
 * (as in Java, where a primitive parameter is applicable before boxing).
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class LuaJavaLib_BooleanAndNumberArgumentTest extends TestBase {

	private Object[] runWithLuaJava(String program) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).installInto(state);
		env.rawset("luajava", call(state, LuaJavaLib.loader(env), "luajava")[0]);
		LuaFunction main = CompilerChunkLoader.of(compilerSettings(), "LuaJavaBooleanAndNumber")
				.loadTextChunk(new Variable(env), "test", program);
		return call(state, main);
	}

	@Test
	public void test_primitive_overload_is_the_nearest() throws Exception {
		Object[] actual = runWithLuaJava("local sb = luajava.newInstance('java.lang.StringBuilder')\n"
				+ "sb:append(true)\n"
				+ "sb:append(1)\n"
				+ "sb:append(2.5)\n"
				+ "local String = luajava.bindClass('java.lang.String')\n"
				+ "return sb:toString(), String:valueOf(1), String:valueOf(1.5)");

		assertThat(actual).isEqualTo(new Object[] { "true12.5", "1", "1.5" });
	}

	@Test
	public void test_primitive_parameter_before_object() throws Exception {
		Object[] actual = runWithLuaJava("local list = luajava.newInstance('java.util.ArrayList')\n"
				+ "list:add('a')\n"
				+ "list:add('b')\n"
				+ "list:remove(0)\n"
				+ "return list:size(), list:get(0)");

		assertThat(actual).isEqualTo(new Object[] { 1L, "b" });
	}

	@Test
	public void test_object_parameter() throws Exception {
		Object[] actual = runWithLuaJava("local Objects = luajava.bindClass('java.util.Objects')\n"
				+ "return Objects:toString(true), Objects:toString(5), Objects:toString(0.5)");

		assertThat(actual).isEqualTo(new Object[] { "true", "5", "0.5" });
	}

}
