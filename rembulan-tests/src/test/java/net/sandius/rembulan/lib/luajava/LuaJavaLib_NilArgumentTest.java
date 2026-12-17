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
 * nil for a parameter of a reference type is {@code null}.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class LuaJavaLib_NilArgumentTest extends TestBase {

	private Object[] runWithLuaJava(String program) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).installInto(state);
		env.rawset("luajava", call(state, LuaJavaLib.loader(env), "luajava")[0]);
		LuaFunction main = CompilerChunkLoader.of(compilerSettings(), "LuaJavaNil")
				.loadTextChunk(new Variable(env), "test", program);
		return call(state, main);
	}

	@Test
	public void test_nil_for_an_object_parameter() throws Exception {
		Object[] actual = runWithLuaJava("local Objects = luajava.bindClass('java.util.Objects')\n"
				+ "return Objects:isNull(nil), Objects:equals(nil, nil), Objects:hashCode(nil)");

		assertThat(actual).isEqualTo(new Object[] { true, true, 0L });
	}

}
