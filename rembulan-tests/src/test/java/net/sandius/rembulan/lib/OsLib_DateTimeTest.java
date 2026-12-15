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

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileSystem;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;
import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.Variable;
import net.sandius.rembulan.compiler.CompilerChunkLoader;
import net.sandius.rembulan.env.RuntimeEnvironment;
import net.sandius.rembulan.env.RuntimeEnvironments;
import net.sandius.rembulan.env.TempFileFactory;
import net.sandius.rembulan.exec.CallException;
import net.sandius.rembulan.exec.DirectCallExecutor;
import net.sandius.rembulan.impl.StateContexts;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.testenv.TestBase;

/**
 * {@code os.date}, {@code os.time} and {@code os.difftime}. The expected values are those of
 * PUC-Lua 5.3.6 on Linux (glibc) with the same time zone ({@code TZ=...}).
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class OsLib_DateTimeTest extends TestBase {

  private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

  /** 2026-06-21 00:00:00 UTC, 02:00:00 CEST. */
  private static final long JUNE_21 = 1782000000L;

  private int chunkCount;

  /** Runs {@code program} with a wall clock fixed at {@code now} in {@code zone}. */
  private Object[] run(ZoneId zone, long now, String program) throws Exception {
    StateContext state = StateContexts.newDefaultInstance();
    RuntimeEnvironment environment =
        new FixedClockEnvironment(Clock.fixed(Instant.ofEpochSecond(now), zone));
    Table env = StandardLibrary.in(environment).installInto(state);
    LuaFunction main = CompilerChunkLoader.of("OsLib_DateTimeTest" + chunkCount++)
        .loadTextChunk(new Variable(env), "test", program);
    return DirectCallExecutor.newExecutor().call(state, main);
  }

  private Object[] run(String program) throws Exception {
    return run(BERLIN, JUNE_21, program);
  }

  private String error(String program) throws Exception {
    try {
      run(program);
    } catch (CallException ex) {
      return ex.getCause().getMessage();
    }
    throw new AssertionError("no error");
  }

  @Test
  public void test_time__without_arguments__is_the_clock() throws Exception {
    assertThat(run("return os.time(), os.time(nil)")).containsExactly(JUNE_21, JUNE_21);
  }

  @Test
  public void test_date__without_arguments__is_c_format_in_local_time() throws Exception {
    assertThat(run("return os.date(), os.date(nil, 0), os.date('!')"))
        .containsExactly("Sun Jun 21 02:00:00 2026", "Thu Jan  1 01:00:00 1970", "");
  }

  @Test
  public void test_date__all_conversions() throws Exception {
    String format = "%a %A %b %B %c %C %d %D %e %F %g %G %h %H %I %j %m %M %n %p %r %R %S %t %T"
        + " %u %U %V %w %W %x %X %y %Y %z %Z %% %Ec %EY %Od %OV";
    Object[] result =
        run("return os.date('" + format + "', 1765000000), os.date('!" + format
            + "', " + JUNE_21 + ")");
    assertThat(result).containsExactly(
        "Sat Saturday Dec December Sat Dec  6 06:46:40 2025 20 06 12/06/25  6 2025-12-06 25 2025"
            + " Dec 06 06 340 12 46 \n AM 06:46:40 AM 06:46 40 \t 06:46:40 6 48 49 6 48 12/06/25"
            + " 06:46:40 25 2025 +0100 CET % Sat Dec  6 06:46:40 2025 2025 06 49",
        "Sun Sunday Jun June Sun Jun 21 00:00:00 2026 20 21 06/21/26 21 2026-06-21 26 2026"
            + " Jun 00 12 172 06 00 \n AM 12:00:00 AM 00:00 00 \t 00:00:00 7 25 25 0 24 06/21/26"
            + " 00:00:00 26 2026 +0000 GMT % Sun Jun 21 00:00:00 2026 2026 21 25");
  }

  @Test
  public void test_date__years_without_padding_and_negative_years() throws Exception {
    // year 0 and -1 (proleptic Gregorian calendar, as glibc)
    assertThat(run("return os.date('!%Y|%C|%y|%G|%g|%F', -62167219200),"
        + " os.date('!%Y|%C|%y|%G|%g|%F', -62198755200)"))
        .containsExactly("0|0|00|-1|99|0-01-01", "-1|-1|99|-2|98|-1-01-01");
  }

  @Test
  public void test_date__keeps_bytes_outside_conversions() throws Exception {
    assertThat(run("return os.date('\\0%Y\\0', 0) == '\\0' .. '1970\\0',"
        + " os.date('\\xe4\\xff%d', 0) == '\\xe4\\xff01'")).containsExactly(true, true);
  }

  @Test
  public void test_date__table() throws Exception {
    assertThat(run("local t = os.date('*t')\n"
        + "return t.year, t.month, t.day, t.hour, t.min, t.sec, t.wday, t.yday, t.isdst"))
        .containsExactly(2026L, 6L, 21L, 2L, 0L, 0L, 1L, 172L, true);
    assertThat(run("local t = os.date('!*t')\n" + "return t.hour, t.isdst"))
        .containsExactly(0L, false);
  }

  @Test
  public void test_date__zone_names() throws Exception {
    // names come from the JDK's locale data: only zones named alike by all JDKs
    String program = "return os.date('%Z %z', 1765000000)";
    assertThat(run(ZoneId.of("Asia/Kolkata"), 0, program)).containsExactly("IST +0530");
    assertThat(run(ZoneId.of("UTC"), 0, program)).containsExactly("UTC +0000");
    assertThat(run(ZoneOffset.UTC, 0, program)).containsExactly("UTC +0000");
    assertThat(run(ZoneOffset.ofHoursMinutes(5, 30), 0, program)).containsExactly("+0530 +0530");
  }

  @Test
  public void test_date__errors() throws Exception {
    assertThat(error("os.date('%Qabc')"))
        .isEqualTo("bad argument #1 to 'date' (invalid conversion specifier '%Qabc')");
    assertThat(error("os.date('ab%E')"))
        .isEqualTo("bad argument #1 to 'date' (invalid conversion specifier '%E')");
    assertThat(error("os.date('%Ez\\0x')"))
        .isEqualTo("bad argument #1 to 'date' (invalid conversion specifier '%Ez')");
    assertThat(error("os.date('%')"))
        .isEqualTo("bad argument #1 to 'date' (invalid conversion specifier '%')");
    assertThat(error("os.date('%Y', 1.5)"))
        .isEqualTo("bad argument #2 to 'date' (number has no integer representation)");
    assertThat(error("os.date('%Y', 2^60)"))
        .endsWith("time result cannot be represented in this installation");
  }

  @Test
  public void test_time__table__defaults_and_normalised_fields() throws Exception {
    assertThat(run("return os.time{year=2026, month=6, day=21}")).containsExactly(JUNE_21 + 10 * 3600);
    // as Lua 5.3.3 and later: the fields get the normalised values
    assertThat(run("local t = {year=2026, month=14, day=31, hour=25, min=61, sec=-1}\n"
        + "local time = os.time(t)\n"
        + "return time, t.year, t.month, t.day, t.hour, t.min, t.sec, t.wday, t.yday, t.isdst"))
        .containsExactly(1804122059L, 2027L, 3L, 4L, 2L, 0L, 59L, 5L, 63L, false);
    assertThat(run("return os.time{year='2026', month='3', day=1.0}")).containsExactly(1772362800L);
  }

  @Test
  public void test_time__daylight_saving_gap_overlap_and_isdst() throws Exception {
    // 2026-03-29 02:30 doesn't exist in Berlin, 2026-10-25 02:30 exists twice
    assertThat(run("return os.time{year=2026, month=3, day=29, hour=2, min=30},"
        + " os.time{year=2026, month=3, day=29, hour=2, min=30, isdst=false},"
        + " os.time{year=2026, month=3, day=29, hour=2, min=30, isdst=true}"))
        .containsExactly(1774747800L, 1774747800L, 1774744200L);
    assertThat(run("return os.time{year=2026, month=10, day=25, hour=2, min=30},"
        + " os.time{year=2026, month=10, day=25, hour=2, min=30, isdst=false},"
        + " os.time{year=2026, month=10, day=25, hour=2, min=30, isdst=true}"))
        .containsExactly(1792888200L, 1792891800L, 1792888200L);
    // isdst against the season: the time is read in the given state
    assertThat(run("return os.time{year=2026, month=1, day=15, isdst=true},"
        + " os.time{year=2026, month=7, day=15, isdst=false}"))
        .containsExactly(1768471200L, 1784113200L);
    // a zone without daylight saving time: one hour more
    assertThat(run(ZoneId.of("UTC"), 0, "return os.time{year=2000, month=1, day=1, hour=0, isdst=true}"))
        .containsExactly(946681200L);
  }

  @Test
  public void test_time__errors() throws Exception {
    assertThat(error("os.time{year=1, month=1, day=1, hour='x'}"))
        .endsWith("field 'hour' is not an integer");
    assertThat(error("os.time{year=1, month=1, day=1, hour=1.5}"))
        .endsWith("field 'hour' is not an integer");
    assertThat(error("os.time{hour=12}")).endsWith("field 'day' missing in date table");
    assertThat(error("os.time{year=2026, day=1}")).endsWith("field 'month' missing in date table");
    assertThat(error("os.time{year=2^31, month=1, day=1}")).endsWith("field 'year' is out-of-bound");
    assertThat(error("os.time{year=2026, month=1, day=-1073741824}"))
        .endsWith("field 'day' is out-of-bound");
    assertThat(error("os.time(5)")).isEqualTo("bad argument #1 to 'time' (table expected, got number)");
  }

  @Test
  public void test_difftime() throws Exception {
    assertThat(run("return os.difftime(10, 3), math.type(os.difftime(10, 3))"))
        .containsExactly(7.0, "float");
    assertThat(error("os.difftime(10)"))
        .isEqualTo("bad argument #2 to 'difftime' (number expected, got no value)");
  }

  /** The system environment, but with a fixed wall clock. */
  private static class FixedClockEnvironment implements RuntimeEnvironment {

    private final RuntimeEnvironment delegate = RuntimeEnvironments.system();
    private final Clock clock;

    FixedClockEnvironment(Clock clock) {
      this.clock = clock;
    }

    @Override
    public Clock wallClock() {
      return clock;
    }

    @Override
    public InputStream standardInput() {
      return delegate.standardInput();
    }

    @Override
    public OutputStream standardOutput() {
      return delegate.standardOutput();
    }

    @Override
    public OutputStream standardError() {
      return delegate.standardError();
    }

    @Override
    public FileSystem fileSystem() {
      return delegate.fileSystem();
    }

    @Override
    public String getEnv(String name) {
      return delegate.getEnv(name);
    }

    @Override
    public double getCpuTime() {
      return delegate.getCpuTime();
    }

    @Override
    public TempFileFactory tempFileFactory() {
      return null;
    }

    @Override
    public String tmpName() throws IOException {
      return delegate.tmpName();
    }

    @Override
    public int execute(String command) throws IOException {
      return delegate.execute(command);
    }

    @Override
    public Process popen(String command, boolean write) throws IOException {
      return delegate.popen(command, write);
    }

    @Override
    public void exit(int status, boolean close) {
      delegate.exit(status, close);
    }

  }

}
