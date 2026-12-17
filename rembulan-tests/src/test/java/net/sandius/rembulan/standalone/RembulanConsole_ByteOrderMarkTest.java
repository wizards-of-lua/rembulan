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

import net.sandius.rembulan.ByteString;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The standalone console skips a UTF-8 byte order mark at the start of a script file and of
 * standard input, before a first line that starts with {@code #}, as PUC-Lua 5.3's
 * {@code luaL_loadfilex} (issue #154).
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class RembulanConsole_ByteOrderMarkTest {

	private static final String BOM = "\uFEFF";

	@Test
	public void test_script_file() throws Exception {
		ConsoleProcess actual = ConsoleProcess.runScript(BOM + "print('bom ok')");
		assertThat(actual.err).isEmpty();
		assertThat(actual.out).isEqualTo("bom ok\n");
	}

	@Test
	public void test_script_file_with_a_shebang_line() throws Exception {
		ConsoleProcess actual = ConsoleProcess.runScript(BOM + "#!/usr/bin/lua\nprint('ok')\nerror('line3')");
		assertThat(actual.status).isEqualTo(1);
		assertThat(actual.out).isEqualTo("ok\n");
		assertThat(firstLine(actual.err)).endsWith(".lua:3: line3");
	}

	@Test
	public void test_standard_input() throws Exception {
		byte[] input = (BOM + "#!/usr/bin/lua\nprint('ok')\nerror('line3')").getBytes(StandardCharsets.UTF_8);
		ConsoleProcess actual = ConsoleProcess.runWithInput(input, "-");
		assertThat(actual.status).isEqualTo(1);
		assertThat(actual.out).isEqualTo("ok\n");
		assertThat(firstLine(actual.err)).isEqualTo("stdin:3: line3");
	}

	/** Only a whole byte order mark is skipped: the bytes of a part of it stay. */
	@Test
	public void test_part_of_a_byte_order_mark_stays() throws Exception {
		assertThat(Utils.skipByteOrderMark(ByteString.fromRaw("\u00ef\u00bbx")))
				.isEqualTo(ByteString.fromRaw("\u00ef\u00bbx"));
		assertThat(Utils.skipByteOrderMark(ByteString.fromRaw("\u00ef\u00bb\u00bf"))).isEqualTo(ByteString.empty());
		assertThat(Utils.skipByteOrderMark(ByteString.fromRaw("x\u00ef\u00bb\u00bf")))
				.isEqualTo(ByteString.fromRaw("x\u00ef\u00bb\u00bf"));
	}

	private static String firstLine(String s) {
		int end = s.indexOf('\n');
		return end >= 0 ? s.substring(0, end) : s;
	}

}
