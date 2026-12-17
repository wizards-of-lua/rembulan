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

import net.sandius.rembulan.Variable;
import net.sandius.rembulan.impl.DefaultTable;
import net.sandius.rembulan.load.LoaderException;
import net.sandius.rembulan.testenv.TestBase;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

/**
 * A numeral is read as in PUC-Lua: the digits, letters {@code a} to {@code f}, dots and
 * exponents with their signs that follow it belong to it, and if the whole is not a valid
 * numeral, it is a malformed number (issue #142). The expected values are PUC-Lua 5.3.6's.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class MalformedNumberTest extends TestBase {

	/** The error message of loading {@code source} as the chunk "t". */
	private static String loadError(String source) {
		try {
			CompilerChunkLoader.of(compilerSettings(), "MalformedNumberTest")
					.loadTextChunk(new Variable(new DefaultTable()), "t", source);
		}
		catch (LoaderException ex) {
			return ex.getLuaStyleErrorMessage();
		}
		throw new AssertionError("compiles: " + source);
	}

	@Test
	public void test_a_number_followed_by_a_letter() throws Exception {
		assertThat(loadError("return 1and 2")).isEqualTo("t:1: malformed number near '1a'");
		assertThat(loadError("for i=1,3do end")).isEqualTo("t:1: malformed number near '3d'");
		assertThat(loadError("local y if true then y=1else y=2 end return y"))
				.isEqualTo("t:1: malformed number near '1e'");
		assertThat(loadError("x = 3a = 4")).isEqualTo("t:1: malformed number near '3a'");
		assertThat(loadError("x = 1\n\ny = 2f")).isEqualTo("t:3: malformed number near '2f'");
		assertThat(loadError("return 0b1")).isEqualTo("t:1: malformed number near '0b1'");
		assertThat(loadError("return 2.5f")).isEqualTo("t:1: malformed number near '2.5f'");
	}

	@Test
	public void test_a_number_followed_by_a_dot() throws Exception {
		assertThat(loadError("return 1.5..2")).isEqualTo("t:1: malformed number near '1.5..2'");
		assertThat(loadError("return 1..2")).isEqualTo("t:1: malformed number near '1..2'");
		assertThat(loadError("return 5..")).isEqualTo("t:1: malformed number near '5..'");
		assertThat(loadError("return 0x1.2.3")).isEqualTo("t:1: malformed number near '0x1.2.3'");
	}

	@Test
	public void test_exponents() throws Exception {
		assertThat(loadError("return 3e2e")).isEqualTo("t:1: malformed number near '3e2e'");
		assertThat(loadError("return 1e+")).isEqualTo("t:1: malformed number near '1e+'");
		assertThat(loadError("return 1e+e+5")).isEqualTo("t:1: malformed number near '1e+e'");
		assertThat(loadError("return 1ee+5")).isEqualTo("t:1: malformed number near '1ee'");
		assertThat(loadError("return 1E5E5")).isEqualTo("t:1: malformed number near '1E5E5'");
		assertThat(loadError("return 1e.5")).isEqualTo("t:1: malformed number near '1e.5'");
		assertThat(loadError("return .5e")).isEqualTo("t:1: malformed number near '.5e'");
		assertThat(loadError("return 0x1p")).isEqualTo("t:1: malformed number near '0x1p'");
		assertThat(loadError("return 0x1p+p+1")).isEqualTo("t:1: malformed number near '0x1p+'");
		assertThat(loadError("return 0x1P+4e")).isEqualTo("t:1: malformed number near '0x1P+4e'");
	}

	@Test
	public void test_hexadecimal_prefix() throws Exception {
		assertThat(loadError("return 0x")).isEqualTo("t:1: malformed number near '0x'");
		assertThat(loadError("return .0x10")).isEqualTo("t:1: malformed number near '.0x10'");
		assertThat(loadError("return 0x..1")).isEqualTo("t:1: malformed number near '0x..1'");
	}

	/** It is a lexical error: before the syntax error that the numeral is where it is. */
	@Test
	public void test_before_a_syntax_error() throws Exception {
		assertThat(loadError("f 1a")).isEqualTo("t:1: malformed number near '1a'");
		assertThat(loadError("return 1 2a")).isEqualTo("t:1: malformed number near '2a'");
	}

	@Test
	public void test_valid_numerals() throws Exception {
		assertThat(run("return 1or 2")).containsExactly(1L);
		assertThat(run("return 0x1p4, .5, 5., 0xA.8p1, 0x.8, 1e5, 1E-2, 0x1P-1"))
				.containsExactly(16.0, 0.5, 5.0, 21.0, 0.5, 100000.0, 0.01, 0.5);
		// e and E are hexadecimal digits: no exponents, the sign is an operator
		assertThat(run("return 0x1e+5, 0xfe+1, 0xE-1, 0x3e-2")).containsExactly(35L, 255L, 13L, 60L);
		assertThat(run("return 3 ..4, 1 ..2, 08, 0X1")).containsExactly("34", "12", 8L, 1L);
		assertThat(run("return 9223372036854775807, 0xffffffffffffffff, 0x10000000000000000"))
				.containsExactly(Long.MAX_VALUE, -1L, 0L);
		assertThat(run("return 9223372036854775808, 9e999"))
				.containsExactly(9223372036854775808.0, Double.POSITIVE_INFINITY);
	}

}
