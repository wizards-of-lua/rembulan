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
import net.sandius.rembulan.Table;
import net.sandius.rembulan.Variable;
import net.sandius.rembulan.env.RuntimeEnvironments;
import net.sandius.rembulan.exec.DirectCallExecutor;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.lib.StandardLibrary;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * A function larger than the node size limit is split into segments, one method each. Jumps
 * between segments and resumption points within them are encoded in an int, which must not
 * overflow for functions with many segments or with many blocks in a segment. No segment may
 * exceed the size limit of a method.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class SegmentedCodeTest extends TestBase {

	private Object[] run(String program, int nodeSizeLimit) throws Exception {
		return run(program, CompilerSettings.defaultSettings().withNodeSizeLimit(nodeSizeLimit));
	}

	private Object[] run(String program, CompilerSettings settings) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).installInto(state);
		LuaFunction main = CompilerChunkLoader.of(settings, "SegmentedCodeTest")
				.loadTextChunk(new Variable(env), "test", program);
		return DirectCallExecutor.newExecutor().call(state, main);
	}

	@Test(timeout = 10000)
	public void test_more_than_256_segments() throws Exception {
		// with 10 nodes per segment, this table literal takes far more than 256 segments
		int n = 1000;
		StringBuilder program = new StringBuilder("local t = {\n");
		for (int i = 0; i < n; i++) {
			program.append("  {x=").append(i).append(", name=\"r").append(i).append("\"},\n");
		}
		program.append("}\n");
		program.append("local sum = 0\n");
		program.append("for i = 1, #t do sum = sum + t[i].x end\n");
		program.append("return #t, sum, t[" + n + "].name\n");

		Object[] actual = run(program.toString(), 10);

		assertThat(actual).isEqualTo(new Object[] { (long) n, (long) n * (n - 1) / 2, "r" + (n - 1) });
	}

	@Test(timeout = 10000)
	public void test_jump_to_a_block_beyond_the_256th_of_its_segment() throws Exception {
		// the ifs make hundreds of small blocks, so the loop head lies far into its segment;
		// the loop body is longer than a segment, so its back edge jumps there from another segment
		StringBuilder program = new StringBuilder("local a, b, s = true, 0, 0\n");
		for (int i = 0; i < 300; i++) {
			program.append("if a then b = b + 1 end\n");
		}
		program.append("for i = 1, 3 do\n");
		for (int i = 0; i < 1000; i++) {
			program.append("  s = s + i\n");
		}
		program.append("end\n");
		program.append("return b, s\n");

		Object[] actual = run(program.toString(), CompilerSettings.DEFAULT_NODE_SIZE_LIMIT);

		assertThat(actual).isEqualTo(new Object[] { 300L, 6000L });
	}

	// functions that add up the first of the outer locals 1, 2, 3, ...; returns the sum of all results
	private static String functionsWithUpvalues(int locals, int functions, int upvalues) {
		StringBuilder program = new StringBuilder("local fs = {}\n");
		for (int i = 1; i <= locals; i++) {
			program.append("local v").append(i).append(" = ").append(i).append("\n");
		}
		for (int i = 1; i <= functions; i++) {
			program.append("fs[").append(i).append("] = function() return 0");
			for (int j = 1; j <= upvalues; j++) {
				program.append(" + v").append(j);
			}
			program.append(" end\n");
		}
		program.append("local sum = 0\n");
		program.append("for i = 1, #fs do sum = sum + fs[i]() end\n");
		program.append("return sum\n");
		return program.toString();
	}

	@Test(timeout = 10000)
	public void test_many_functions_with_many_upvalues() throws Exception {
		String program = functionsWithUpvalues(150, 200, 150);

		Object[] actual = run(program, CompilerSettings.DEFAULT_NODE_SIZE_LIMIT);

		assertThat(actual).isEqualTo(new Object[] { 200L * (150 * 151 / 2) });
	}

	@Test(timeout = 10000)
	public void test_many_functions_and_many_locals_with_debug_hooks() throws Exception {
		// with debug hooks, a function also gets the outer locals that it doesn't use
		String program = functionsWithUpvalues(150, 200, 1);

		Object[] actual = run(program, CompilerSettings.defaultSettings().withDebugHooks(true));

		assertThat(actual).isEqualTo(new Object[] { 200L });
	}

	@Test(timeout = 10000)
	public void test_a_function_with_more_upvalues_than_nodes_in_a_segment() throws Exception {
		String program = functionsWithUpvalues(20, 5, 20);

		for (int limit = 1; limit <= 30; limit++) {
			Object[] actual = run(program, limit);

			assertThat(actual).isEqualTo(new Object[] { 5L * (20 * 21 / 2) });
		}
	}

}
