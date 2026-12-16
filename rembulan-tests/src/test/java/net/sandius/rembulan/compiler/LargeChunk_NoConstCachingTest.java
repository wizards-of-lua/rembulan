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

/**
 * {@link LargeChunkTest}'s chunks compile and run without constant caching too (issue #122): the
 * constants that a class file can't hold in the code come from the packed constants then.
 */
public class LargeChunk_NoConstCachingTest extends LargeChunkTest {

	@Override
	protected CompilerSettings settings() {
		return compilerSettings().withConstCaching(false);
	}

}
