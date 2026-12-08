package net.sandius.rembulan.standalone;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.Test;

import net.sandius.rembulan.ByteString;

/**
 * The standalone console reads script files and standard input as bytes, as Lua does (#72), so
 * that string literals keep their bytes: UTF-8 ones (#50) and others.
 */
public class Utils_ReadFileTest {

  @Test
  public void test_a_file_is_read_as_its_bytes() throws Exception {
    Path file = Files.createTempFile("rembulan-bytes", ".lua");
    try {
      byte[] bytes = "return \"汉字?\"".getBytes(StandardCharsets.UTF_8);
      bytes[bytes.length - 2] = (byte) 0xff;  // not UTF-8
      Files.write(file, bytes);
      assertThat(Utils.readFile(file.toString())).isEqualTo(ByteString.copyOf(bytes));
    } finally {
      Files.delete(file);
    }
  }

  @Test
  public void test_a_shebang_line_is_skipped_but_not_its_newline() throws Exception {
    assertThat(Utils.skipLeadingShebang(ByteString.fromRaw("#!/usr/bin/lua\nreturn '\u00ff'")))
        .isEqualTo(ByteString.fromRaw("\nreturn '\u00ff'"));
    assertThat(Utils.skipLeadingShebang(ByteString.fromRaw("return 1")))
        .isEqualTo(ByteString.fromRaw("return 1"));
  }

}
