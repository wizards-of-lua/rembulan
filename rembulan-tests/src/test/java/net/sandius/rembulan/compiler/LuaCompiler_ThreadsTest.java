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

import net.sandius.rembulan.testenv.TestBase;
import net.sandius.rembulan.util.ByteVector;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Threads that compile at the same time don't influence each other's results: the classes are the
 * same as those of a single compilation, also in the ticks that they register.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class LuaCompiler_ThreadsTest extends TestBase {

	private static final int THREADS = 4;
	private static final int COMPILATIONS = 4000;

	private static Map<String, ByteVector> compile() throws Exception {
		String program = "local a = 1 for i = 1, 3 do a = a + i end return a";
		return new LuaCompiler(CompilerSettings.defaultSettings()).compile(program, "test", "Test").classMap();
	}

	@Test(timeout = 60000)
	public void test_compilations_at_the_same_time() throws Exception {
		Map<String, ByteVector> expected = compile();

		ExecutorService executor = Executors.newFixedThreadPool(THREADS);
		try {
			List<Future<Map<String, ByteVector>>> results = new ArrayList<>();
			for (int i = 0; i < COMPILATIONS; i++) {
				results.add(executor.submit(LuaCompiler_ThreadsTest::compile));
			}

			int different = 0;
			for (Future<Map<String, ByteVector>> result : results) {
				if (!result.get().equals(expected)) {
					different++;
				}
			}
			assertThat(different).isEqualTo(0);
		}
		finally {
			executor.shutdownNow();
		}
	}

}
