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
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.load.ChunkLoader;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * The package library without a runtime environment: no searchers that need one, as
 * {@link ModuleLib#installInto} describes.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class ModuleLib_InstallTest extends TestBase {

	private static final String PROGRAM = "package.preload.m = function() return 'm' end\n"
			+ "return #package.searchers, package.path, require('m')";

	private static Object[] runWithoutRuntimeEnvironment(ChunkLoader chunkLoader, ClassLoader classLoader)
			throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		Table env = state.newTable();
		ModuleLib.installInto(state, env, null, chunkLoader, classLoader);
		ChunkLoader loader = CompilerChunkLoader.of(compilerSettings(), "ModuleLibInstall");
		LuaFunction main = loader.loadTextChunk(new Variable(env), "test", PROGRAM);
		return call(state, main);
	}

	@Test
	public void test_chunk_loader_without_runtime_environment() throws Exception {
		Object[] actual = runWithoutRuntimeEnvironment(
				CompilerChunkLoader.of(compilerSettings(), "ModuleLibModules"), null);

		assertThat(actual).isEqualTo(new Object[] { 1L, null, "m" });
	}

	@Test
	public void test_class_loader_without_runtime_environment() throws Exception {
		Object[] actual = runWithoutRuntimeEnvironment(null, getClass().getClassLoader());

		assertThat(actual).isEqualTo(new Object[] { 1L, null, "m" });
	}

}
