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
 * The compatibility with Lua 5.2 ({@link StandardLibrary#withCompat52(boolean)}): off by default;
 * when on, the functions, {@code bit32} and {@code __ipairs} work as in PUC-Lua 5.3 built with
 * {@code LUA_COMPAT_5_2} (its default build). The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class Compat52LibTest extends TestBase {

	/** Like {@link #run}, but with the compatibility with Lua 5.2. */
	private Object[] runCompat52(String program) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).withCompat52(true)
				.installInto(state);
		ChunkLoader loader = CompilerChunkLoader.of(compilerSettings(), "Compat52LibTest");
		LuaFunction main = loader.loadTextChunk(new Variable(env), "test", program);
		return call(state, main);
	}

	@Test
	public void test_default_has_no_compat52() throws Exception {
		String program = String.join("\n",
				"local t = setmetatable({1, 2}, {__ipairs = function() error('called') end})",
				"local n = 0",
				"for _, v in ipairs(t) do n = n + v end",
				"return n, math.pow, math.atan2, math.cosh, math.frexp, math.ldexp, math.log10,",
				"  bit32, package.loaded.bit32");

		Object[] actual = run(program);

		assertThat(actual).isEqualTo(new Object[] { 3L, null, null, null, null, null, null, null, null });
	}

	@Test
	public void test_math_functions() throws Exception {
		String program = String.join("\n",
				"return math.atan2 == math.atan, math.atan2(1, -1),",
				"  math.pow(2, 10), math.pow(1, 0/0), math.pow(-1, 1/0), math.pow('2', '3'),",
				"  math.cosh(2), math.sinh(1), math.tanh(0.5), math.log10(1000), math.log10(2), math.cosh('0')");

		Object[] actual = runCompat52(program);

		assertThat(actual).isEqualTo(new Object[] {
				true, 2.3561944901923448,
				1024.0, 1.0, 1.0, 8.0,
				3.7621956910836314, 1.1752011936438014, 0.46211715726000974, 3.0, 0.3010299956639812, 1.0 });
	}

	@Test
	public void test_math_frexp_and_ldexp() throws Exception {
		String program = String.join("\n",
				"local a, b = math.frexp(5e-324)",
				"local c, d = math.frexp(-3)",
				"local e, f = math.frexp(0)",
				"local g, h = math.frexp(1/0)",
				"return a, b, c, d, e, f, g, h,",
				"  math.ldexp(1, 2^32 + 1), math.ldexp(1.5, -1075), math.ldexp(3, 1023), math.ldexp(-0.75, 2)");

		Object[] actual = runCompat52(program);

		assertThat(actual).isEqualTo(new Object[] {
				0.5, -1073L, -0.75, 2L, 0.0, 0L, Double.POSITIVE_INFINITY, 0L,
				2.0, 4.9406564584124654e-324, Double.POSITIVE_INFINITY, -3.0 });
	}

	@Test
	public void test_bit32_logical() throws Exception {
		String program = String.join("\n",
				"return bit32.band(), bit32.band(0xF0F0F0F0, 0xFF00FF00, -1), bit32.bor(-1),",
				"  bit32.bor(1, 2, 4.0, '8'), bit32.bxor(1, 3), bit32.btest(1, 2), bit32.btest(3, 2),",
				"  bit32.bnot(0), bit32.bnot(-1), package.loaded.bit32 == bit32");

		Object[] actual = runCompat52(program);

		assertThat(actual).isEqualTo(new Object[] {
				4294967295L, 4026593280L, 4294967295L,
				15L, 2L, false, true,
				4294967295L, 0L, true });
	}

	@Test
	public void test_bit32_shift_and_rotate() throws Exception {
		String program = String.join("\n",
				"return bit32.lshift(1, 31), bit32.lshift(1, 32), bit32.lshift(3, -1), bit32.rshift(-1, 4),",
				"  bit32.rshift(1, -4), bit32.lshift(1, math.mininteger), bit32.rshift(-1, math.mininteger),",
				"  bit32.arshift(-2^31, 4), bit32.arshift(2^31, 32), bit32.arshift(0x40000000, 4),",
				"  bit32.arshift(-1, -1), bit32.arshift(-1, math.mininteger),",
				"  bit32.lrotate(0x80000001, 1), bit32.rrotate(1, 1), bit32.lrotate(0x12345678, 36),",
				"  bit32.rrotate(0x12345678, -4), bit32.lrotate(5, math.mininteger)");

		Object[] actual = runCompat52(program);

		assertThat(actual).isEqualTo(new Object[] {
				2147483648L, 0L, 1L, 268435455L,
				16L, 0L, 0L,
				4160749568L, 4294967295L, 67108864L,
				4294967294L, 0L,
				3L, 2147483648L, 591751041L,
				591751041L, 5L });
	}

	@Test
	public void test_bit32_extract_and_replace() throws Exception {
		String program = String.join("\n",
				"return bit32.extract(0xABCD, 4, 8), bit32.extract(-1, 31), bit32.extract(0x12345678, 0, 32),",
				"  bit32.replace(0, 0xFF, 8, 8), bit32.replace(-1, 0, 31), bit32.replace(0x12345678, 0xABCDEF97, 4, 12)");

		Object[] actual = runCompat52(program);

		assertThat(actual).isEqualTo(new Object[] { 188L, 1L, 305419896L, 65280L, 2147483647L, 305461624L });
	}

	@Test
	public void test_errors() throws Exception {
		String program = String.join("\n",
				"local function msg(f) return (select(2, pcall(f))) end",
				"return msg(function() return bit32.extract(1, 30, 3) end),",
				"  msg(function() return bit32.extract(1, -1) end),",
				"  msg(function() return bit32.replace(1, 2, 0, 0) end),",
				"  msg(function() return bit32.lshift({}, {}) end),",
				"  msg(function() return bit32.band(1, 1.5) end),",
				"  msg(function() return math.ldexp(1, 0.5) end),",
				"  msg(function() return math.pow(2) end)");

		Object[] actual = runCompat52(program);

		assertThat(actual).isEqualTo(new Object[] {
				"test:2: trying to access non-existent bits",
				"test:3: bad argument #2 to 'extract' (field cannot be negative)",
				"test:4: bad argument #4 to 'replace' (width must be positive)",
				"test:5: bad argument #2 to 'lshift' (number expected, got table)",
				"test:6: bad argument #2 to 'band' (number has no integer representation)",
				"test:7: bad argument #2 to 'ldexp' (number has no integer representation)",
				"test:8: bad argument #2 to 'pow' (number expected, got no value)" });
	}

	@Test
	public void test_ipairs_calls_the_metamethod() throws Exception {
		String program = String.join("\n",
				"local t = setmetatable({10, 20, 30}, {__ipairs = function(self)",
				"  return function(s, i) if i < 2 then return i + 1, s[i + 1] * 2 end end, self, 0, 'extra'",
				"end})",
				"local r = {}",
				"for i, v in ipairs(t) do r[#r + 1] = i .. '=' .. v end",
				"local u = setmetatable({}, {__ipairs = function() return 1 end})",
				"local w = setmetatable({}, {__index = function(_, k) if k <= 2 then return k * 11 end end})",
				"local n = 0",
				"for _, v in ipairs(w) do n = n + v end",
				"return table.concat(r, ' '), select('#', ipairs(t)), select('#', ipairs(u)), ipairs(u), n,",
				"  select(2, pcall(ipairs, setmetatable({}, {__ipairs = 42})))");

		Object[] actual = runCompat52(program);

		assertThat(actual).isEqualTo(new Object[] {
				"1=20 2=40", 3L, 3L, 1L, 33L, "attempt to call a number value" });
	}

	/**
	 * Unlike in PUC-Lua (attempt to yield across a C-call boundary), the metamethod may yield,
	 * as with {@code __pairs}.
	 */
	@Test
	public void test_ipairs_metamethod_may_yield() throws Exception {
		String program = String.join("\n",
				"local co = coroutine.wrap(function()",
				"  local y = setmetatable({}, {__ipairs = function(self)",
				"    coroutine.yield('y')",
				"    return next, {7}, nil",
				"  end})",
				"  local r = 0",
				"  for _, v in ipairs(y) do r = r + v end",
				"  return r",
				"end)",
				"return co(), co()");

		Object[] actual = runCompat52(program);

		assertThat(actual).isEqualTo(new Object[] { "y", 7L });
	}

}
