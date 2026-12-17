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

package net.sandius.rembulan.lib;

import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.Variable;
import net.sandius.rembulan.compiler.CompilerChunkLoader;
import net.sandius.rembulan.env.RuntimeEnvironments;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.load.ChunkLoader;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * math.modf converts a string to a float first, and acos, asin and log with base 10 give a NaN
 * without the sign bit for an argument outside their domain, as in Lua 5.3 (issue #159). The
 * expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class MathLib_StringModfNaNSignTest extends TestBase {

	@Test
	public void test_modf_of_strings() throws Exception {
		String program = "local a, b = math.modf('9007199254740993')\n"
				+ "local c, d = math.modf('9223372036854775807')\n"
				+ "local e, f = math.modf('5')\n"
				+ "local g, h = math.modf('-5.5')\n"
				+ "return a, b, c, d, e, f, g, h";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] {
				9007199254740992L, 0.0, 9.223372036854775807E18, 0.0, 5L, 0.0, -5L, -0.5 });
	}

	@Test
	public void test_nan_outside_the_domain() throws Exception {
		String program = "return tostring(math.acos(2)), tostring(math.asin(-2)), tostring(math.acos(1/0)),\n"
				+ "  tostring(math.asin(-1/0)), tostring(math.log(-1, 10)), tostring(math.log(-1/0, 10))";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "nan", "nan", "nan", "nan", "nan", "nan" });
	}

	@Test
	public void test_nan_argument_passes_through() throws Exception {
		String program = "local n = math.log(-1)\n"
				+ "return tostring(n), tostring(math.acos(n)), tostring(math.asin(n)), tostring(math.log(n, 10))";
		Object[] actual = run(program);
		assertThat(actual).isEqualTo(new Object[] { "-nan", "-nan", "-nan", "-nan" });
	}

	@Test
	public void test_compat52_log10() throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).withCompat52(true)
				.installInto(state);
		ChunkLoader loader = CompilerChunkLoader.of(compilerSettings(), "MathLib_StringModfNaNSignTest");
		LuaFunction main = loader.loadTextChunk(new Variable(env), "test",
				"return tostring(math.log10(-1)), tostring(math.log10(math.log(-1))), math.log10(100)");
		assertThat(call(state, main)).isEqualTo(new Object[] { "nan", "-nan", 2.0 });
	}

}
