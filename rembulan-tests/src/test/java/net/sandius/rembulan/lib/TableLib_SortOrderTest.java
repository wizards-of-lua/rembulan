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
import net.sandius.rembulan.exec.CallPausedException;
import net.sandius.rembulan.exec.Continuation;
import net.sandius.rembulan.exec.DirectCallExecutor;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * {@code table.sort} sorts as Lua 5.3 does (issue #157): elements that the order does not tell
 * apart end up in the same order, the same comparisons are made in the same order, with the
 * same operands, and the same invalid order functions are detected; also when the sort is
 * paused or the comparison function yields. The expected values are PUC-Lua 5.3.6's, the long
 * ones as hashes of the orders.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class TableLib_SortOrderTest extends TestBase {

	// a generator that gives the same numbers in PUC-Lua and Rembulan, and a hash of a sequence
	private static final String GEN = "local seed = 42\n"
			+ "local function rnd(m) seed = (seed * 1103515245 + 12345) % 2147483648; return seed % m end\n"
			+ "local function hash(h, x) return (h * 31 + x) % 1000000007 end\n";

	// for the sizes 2 to 100, a hash of the order of records with 4 different keys sorted by key
	private static final String RECORDS = GEN + "local r = {}\n"
			+ "for n = 2, 100 do\n"
			+ "  local t = {} for i = 1, n do t[i] = {k = rnd(4), id = i} end\n"
			+ "  sort(t, function(a, b) return a.k < b.k end)\n"
			+ "  local h = 0 for i = 1, n do h = hash(h, t[i].id) end\n"
			+ "  r[#r + 1] = h\n"
			+ "end\n"
			+ "return table.concat(r, ' ')";

	// the comparison function yields before each comparison
	private static final String YIELDING_SORT = "local function sort(t, f)\n"
			+ "  local co = coroutine.wrap(function()\n"
			+ "    table.sort(t, function(a, b) coroutine.yield() return f(a, b) end) return 'done'\n"
			+ "  end)\n"
			+ "  while co() ~= 'done' do end\n"
			+ "end\n";

	// the reads and writes of a proxy table
	private static final String PROXY = "local store, log = {5, 3, 4, 1, 2}, {}\n"
			+ "local p = setmetatable({}, {__index = function(_, k) log[#log + 1] = 'r' .. k; return store[k] end,\n"
			+ "  __newindex = function(_, k, v) log[#log + 1] = 'w' .. k; store[k] = v end, __len = function() return #store end})\n"
			+ "table.sort(p) return table.concat(store, ','), table.concat(log, ' ')";

	private static final String PROXY_LOG = "r1 r5 w1 w5 r3 r1 r5 r3 r4 w3 w4 r2 r3 r4 r3 w4 w4 r1 r3 w1 w3 r2 r1 r3 w2 w3";

	// the result of a call, or its error message without the position
	private static final String MESSAGE = "local function m(f) local ok, e = pcall(f); return ok or (e:gsub('^[^:]*:%d+: ', '')) end\n";

	private static final String RECORDS_ORDER = "63 1026 31810 1074495 115594911 385263453 983244760 41521060 383427984 985052998 "
			+ "438527243 284406676 926676623 362930198 507903851 515094681 274079793 299626203 "
			+ "143772019 812231942 635035722 237212 897207687 872955822 639386067 253613210 967442852 "
			+ "860331714 341661777 738075093 152913329 604100944 301486393 940975794 92391772 708757885 "
			+ "731361217 917789774 691840136 576547576 798333330 197437701 295767991 60628133 151058318 "
			+ "926485400 597785618 712180248 382325788 555443150 455163228 801008738 223818482 "
			+ "997869515 287746149 140149289 446135302 511456191 470107512 446356142 554856637 "
			+ "416661055 83862605 350422077 367684662 363917096 734255823 812366549 117272706 121114234 "
			+ "866508020 103827773 575389459 367361858 87457518 423812941 185407010 566410384 286024776 "
			+ "291080770 320661383 358527804 920695294 645129307 990718693 808527227 75392374 3819556 "
			+ "287830742 18926696 64623775 874463728 27427454 380140661 983587005 296279128 662252914 "
			+ "236535854 695246759";

	private static final String NUMBERS_ORDER = "11 2212 8040 1110150 29647104 919240095 529196205 983175251 771496811 743584021 "
			+ "183290887 355682029 390743680 776373339 484983029 774186246 283449680 188547619 "
			+ "470675256 387602929 553076863 118635824 51372539 524899753 380114728 878872407 732202310 "
			+ "31880045 780891425 750155732 313702893 164825683 495657558 881424951 795770910 247394858 "
			+ "379579430 781234149 198976308 820614197 693518553 494751170 28206887 407214960 992701084 "
			+ "20988396 222825305 982611407 416213483 188766360 695892193 951201636 259549820 302753479 "
			+ "644607254 927472709 762497279 978751139 922436269 754433688 902166158 581130647 "
			+ "302935759 282372768 313532461 925365213 677920040 378495509 433778878 867082233 "
			+ "536276043 317259434 551594561 412902943 84369331 402191323 854355984 307769569 434048862 "
			+ "666668000 468726243 31245546 429022756 790785475 493555763 258749096 147312110 934067242 "
			+ "552958184 609814100 106562432 745408278 663187546 412274267 4298389 503664401 333672166 "
			+ "30393381 560700015";

	private static final String COMPARISONS = "8<7 4<7 3<7 10<7 7<5 6<7 2<7 9<7 7<9 7<2 5<7 1<7 8<7 7<6 1<7 0<7 7<7 7<10 7<3 7<7 7<3 "
			+ "8<10 9<8 10<9 8<9 9<9 9<10 9<7 9<9 9<7 10<10 9<10 7<8 8<7 8<8 3<4 2<3 3<3 3<1 5<3 3<6 "
			+ "3<1 6<3 3<5 3<0 2<3 6<3 3<2 2<2 1<2 1<2 0<2 2<2 2<0 0<1 1<0 1<1 4<5 6<4 5<6 5<5 5<3 6<5 "
			+ "5<6 5<3 3<4 6<5 6<5 6<6";

	@Test
	public void test_records_with_equal_keys() throws Exception {
		Object[] actual = run("local t = {{1, 'a'}, {1, 'b'}, {0, 'c'}, {1, 'd'}, {0, 'e'}, {2, 'f'}, {1, 'g'}, {2, 'h'}}\n"
				+ "table.sort(t, function(x, y) return x[1] < y[1] end)\n"
				+ "local r = {} for i, v in ipairs(t) do r[i] = v[1] .. v[2] end return table.concat(r, ' ')");
		assertThat(actual).isEqualTo(new Object[] { "0e 0c 1a 1g 1d 1b 2f 2h" });
	}

	@Test
	public void test_random_records_with_equal_keys() throws Exception {
		assertThat(run("local sort = table.sort\n" + RECORDS)).isEqualTo(new Object[] { RECORDS_ORDER });
	}

	@Test
	public void test_equal_integers_and_floats() throws Exception {
		// all numbers, sorted without metamethods
		Object[] actual = run("local t = {1, 1.0, 0, -0.0, 0.0} table.sort(t)\n"
				+ "local r = {} for i, v in ipairs(t) do r[i] = tostring(v) end return table.concat(r, ' ')");
		assertThat(actual).isEqualTo(new Object[] { "0.0 -0.0 0 1.0 1" });
	}

	@Test
	public void test_random_equal_integers_and_floats() throws Exception {
		Object[] actual = run(GEN + "local V = {0, 0.0, -0.0, 1, 1.0, 2, 2.0, 3, 3.0}\n"
				+ "local r = {}\n"
				+ "for n = 2, 100 do\n"
				+ "  local t = {} for i = 1, n do t[i] = V[rnd(9) + 1] end\n"
				+ "  table.sort(t)\n"
				+ "  local h = 0\n"
				+ "  for i = 1, n do\n"
				+ "    local v = t[i]\n"
				+ "    h = hash(h, math.type(v) == 'integer' and v * 3 or 1 / v < 0 and 1 or math.tointeger(v) * 3 + 2)\n"
				+ "  end\n"
				+ "  r[#r + 1] = h\n"
				+ "end\n"
				+ "return table.concat(r, ' ')");
		assertThat(actual).isEqualTo(new Object[] { NUMBERS_ORDER });
	}

	@Test
	public void test_lt_metamethods() throws Exception {
		Object[] actual = run(GEN + "local mt = {__lt = function(a, b) return a.k < b.k end}\n"
				+ "local t = {} for i = 1, 30 do t[i] = setmetatable({k = rnd(3), id = i}, mt) end\n"
				+ "table.sort(t) local r = {} for i = 1, 30 do r[i] = t[i].id end return table.concat(r, ' ')");
		assertThat(actual).isEqualTo(new Object[] { "1 19 12 22 28 8 15 6 20 29 21 24 14 4 5 25 9 23 26 2 27 13 3 11 16 10 17 7 18 30" });
	}

	@Test
	public void test_the_comparisons() throws Exception {
		Object[] actual = run("local t = {} for i = 1, 20 do t[i] = (i * 7) % 11 end\n"
				+ "local log = {} table.sort(t, function(a, b) log[#log + 1] = a .. '<' .. b; return a < b end)\n"
				+ "return #log, table.concat(log, ' ')");
		assertThat(actual).isEqualTo(new Object[] { 69L, COMPARISONS });
	}

	@Test
	public void test_the_reads_and_writes() throws Exception {
		assertThat(run(PROXY)).isEqualTo(new Object[] { "1,2,3,4,5", PROXY_LOG });
	}

	@Test
	public void test_invalid_order_functions() throws Exception {
		Object[] actual = run(MESSAGE + "local le = function(a, b) return a <= b end\n"
				+ "return m(function() table.sort({5, 5, 5}, le) end), m(function() table.sort({9, 8, 7, 6, 5, 4, 3, 2, 1}, le) end),\n"
				+ "  m(function() table.sort({1, 2, 3, 4}, function() return true end) end)");
		assertThat(actual).isEqualTo(new Object[] { true,
				"invalid order function for sorting", "invalid order function for sorting" });
	}

	@Test
	public void test_random_invalid_order_functions() throws Exception {
		// whether le sorts arrays of the sizes 2 to 40
		Object[] actual = run(GEN + MESSAGE + "local le = function(a, b) return a <= b end local r = {}\n"
				+ "for n = 2, 40 do local t = {} for i = 1, n do t[i] = rnd(5) end\n"
				+ "  r[#r + 1] = m(function() table.sort(t, le) end) == true and 'ok' or 'x' end\n"
				+ "return table.concat(r, '')");
		assertThat(actual).isEqualTo(new Object[] { "okokxokxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx" });
	}

	@Test
	public void test_values_that_cannot_be_compared() throws Exception {
		Object[] actual = run(MESSAGE + "return m(function() table.sort({'x', 1}) end), m(function() table.sort({1, 'x'}) end),\n"
				+ "  m(function() table.sort({1, 2, 'x'}) end), m(function() table.sort({true, false}) end)");
		assertThat(actual).isEqualTo(new Object[] {
				"attempt to compare number with string", "attempt to compare string with number",
				"attempt to compare string with number", "attempt to compare two boolean values" });
	}

	@Test
	public void test_a_comparison_function_that_yields() throws Exception {
		assertThat(run(YIELDING_SORT + RECORDS)).isEqualTo(new Object[] { RECORDS_ORDER });
	}

	@Test
	public void test_paused_after_every_tick() throws Exception {
		assertThat(runPaused("local sort = table.sort\n" + RECORDS)).isEqualTo(new Object[] { RECORDS_ORDER });
		assertThat(runPaused(PROXY)).isEqualTo(new Object[] { "1,2,3,4,5", PROXY_LOG });
	}

	/** Runs the program, pausing it after every tick and resuming it; its results. */
	private static Object[] runPaused(String program) throws Exception {
		StateContext state = StateContexts.newDefaultInstance();
		Table env = StandardLibrary.in(RuntimeEnvironments.system()).installInto(state);
		LuaFunction main = CompilerChunkLoader.of(compilerSettings(), "SortOrderTest")
				.loadTextChunk(new Variable(env), "sort", program);
		DirectCallExecutor executor = DirectCallExecutor.newExecutorWithTickLimit(1);
		Continuation continuation = null;
		while (true) {
			try {
				return continuation == null ? executor.call(state, main) : executor.resume(continuation);
			}
			catch (CallPausedException ex) {
				continuation = ex.getContinuation();
			}
		}
	}

}
