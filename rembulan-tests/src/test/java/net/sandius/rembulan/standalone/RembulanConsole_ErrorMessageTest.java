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

package net.sandius.rembulan.standalone;

import org.junit.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The standalone console writes the error that ends a script with its position, also when a
 * library function raised it about an argument (issue #114).
 */
public class RembulanConsole_ErrorMessageTest {

	@Test
	public void test_bad_argument() throws Exception {
		ConsoleProcess actual = ConsoleProcess.runScript("local x = 1\nstring.rep()");
		assertThat(actual.status).isEqualTo(1);
		assertThat(firstLine(actual.err))
				.endsWith(".lua:2: bad argument #1 to 'rep' (string expected, got no value)");
	}

	@Test
	public void test_error() throws Exception {
		ConsoleProcess actual = ConsoleProcess.runScript("local x = 1\nerror('boom')");
		assertThat(actual.status).isEqualTo(1);
		assertThat(firstLine(actual.err)).endsWith(".lua:2: boom");
	}

	private static String firstLine(String s) {
		int end = s.indexOf('\n');
		return end >= 0 ? s.substring(0, end) : s;
	}

}
