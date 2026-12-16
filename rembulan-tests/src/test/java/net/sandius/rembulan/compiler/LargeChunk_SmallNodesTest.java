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

import org.junit.Test;

/**
 * {@link LargeChunkTest}'s chunks compile and run with a small node size limit too (issue #122):
 * the run method reaches the many methods the code is split into through dispatcher methods. And
 * the smallest limit, 1, works.
 */
public class LargeChunk_SmallNodesTest extends LargeChunkTest {

	@Override
	protected CompilerSettings settings() {
		return compilerSettings().withNodeSizeLimit(10);
	}

	@Test
	public void test_node_size_limit_of_1() throws Exception {
		Object[] actual = run(compilerSettings().withNodeSizeLimit(1), String.join("\n",
				"local a = 1",
				"local b = 2",
				"return a + b"));

		assertThat(actual).isEqualTo(new Object[] { 3L });
	}

}
