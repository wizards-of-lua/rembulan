/*
 * Copyright 2016 Miroslav Janíček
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
 *
 * --
 * Portions of this file are licensed under the Lua license. For Lua
 * licensing details, please visit
 *
 *     http://www.lua.org/license.html
 *
 * Copyright (C) 1994-2016 Lua.org, PUC-Rio.
 *
 * Permission is hereby granted, free of charge, to any person obtaining
 * a copy of this software and associated documentation files (the
 * "Software"), to deal in the Software without restriction, including
 * without limitation the rights to use, copy, modify, merge, publish,
 * distribute, sublicense, and/or sell copies of the Software, and to
 * permit persons to whom the Software is furnished to do so, subject to
 * the following conditions:
 *
 * The above copyright notice and this permission notice shall be
 * included in all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 * EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF
 * MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.
 * IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY
 * CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT,
 * TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE
 * SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package net.sandius.rembulan.lib;

import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import net.sandius.rembulan.ByteString;
import net.sandius.rembulan.Conversions;
import net.sandius.rembulan.LuaRuntimeException;
import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.env.RuntimeEnvironment;
import net.sandius.rembulan.impl.NonsuspendableFunctionException;
import net.sandius.rembulan.runtime.AbstractFunction0;
import net.sandius.rembulan.runtime.ExecutionContext;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.runtime.ResolvedControlThrowable;
import net.sandius.rembulan.runtime.ReturnBuffer;

/**
 * The operating system library, installed as the table {@code os}.
 *
 * <p>
 * Most of its functions use the runtime environment given to
 * {@link #installInto(StateContext, Table, RuntimeEnvironment) installInto}: the current time and
 * time zone, the CPU time, environment variables, the file system, temporary file names, the shell
 * and ending the program. The runtime environment decides what a script may do: its methods may
 * raise an error. Without a runtime environment, these functions raise the error "no runtime
 * environment"; {@code os.difftime} and {@code os.setlocale} need none.
 * </p>
 */
public final class OsLib {

  static final LuaFunction DIFFTIME = new DiffTime();
  static final LuaFunction SETLOCALE = new SetLocale();

  private static final ByteString EXIT = ByteString.constOf("exit");
  private static final ByteString C_LOCALE = ByteString.constOf("C");
  private static final ByteString CATEGORY_ALL = ByteString.constOf("all");
  private static final List<String> CATEGORIES =
      Arrays.asList("all", "collate", "ctype", "monetary", "numeric", "time");

  /**
   * Returns a function {@code os.clock} that uses the runtime environment
   * {@code runtimeEnvironment}.
   *
   * <p>
   * The following is the corresponding entry from the Lua Reference Manual:
   * </p>
   *
   * <blockquote> {@code os.clock ()}
   *
   * <p>
   * Returns an approximation of the amount in seconds of CPU time used by the program.
   * </p>
   * </blockquote>
   *
   * <p>
   * Rembulan asks {@link RuntimeEnvironment#getCpuTime()}.
   * </p>
   *
   * @param runtimeEnvironment the runtime environment, may be {@code null}: then the function
   *          raises the error "no runtime environment"
   * @return the {@code os.clock} function
   *
   * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-os.clock"> the Lua 5.3 Reference
   *      Manual entry for <code>os.clock</code></a>
   */
  public static LuaFunction clock(RuntimeEnvironment runtimeEnvironment) {
    return new Clock(runtimeEnvironment);
  }

  /**
   * Returns a function {@code os.date} that uses the runtime environment
   * {@code runtimeEnvironment}.
   *
   * <p>
   * The following is the corresponding entry from the Lua Reference Manual:
   * </p>
   *
   * <blockquote> {@code os.date ([format [, time]])}
   *
   * <p>
   * Returns a string or a table containing date and time, formatted according to the given string
   * format.
   * </p>
   *
   * <p>
   * If the time argument is present, this is the time to be formatted (see the {@code os.time}
   * function for a description of this value). Otherwise, {@code date} formats the current time.
   * </p>
   *
   * <p>
   * If format starts with '{@code !}', then the date is formatted in Coordinated Universal Time.
   * After this optional character, if format is the string {@code "*t"}, then {@code date} returns
   * a table with the following fields: {@code year}, {@code month} (1–12), {@code day} (1–31),
   * {@code hour} (0–23), {@code min} (0–59), {@code sec} (0–61), {@code wday} (weekday, Sunday is
   * 1), {@code yday} (day of the year), and {@code isdst} (daylight saving flag, a boolean). This
   * last field may be absent if the information is not available.
   * </p>
   *
   * <p>
   * If format is not {@code "*t"}, then date returns the date as a string, formatted according to
   * the same rules as the ISO C function {@code strftime}.
   * </p>
   *
   * <p>
   * When called without arguments, date returns a reasonable date and time representation that
   * depends on the host system and on the current locale. (More specifically, {@code os.date()} is
   * equivalent to {@code os.date("%c")}.)
   * </p>
   *
   * <p>
   * On non-POSIX systems, this function may be not thread safe because of its reliance on C
   * function {@code gmtime} and C function {@code localtime}.
   * </p>
   * </blockquote>
   *
   * <p>
   * Rembulan takes the current time and the local time zone from
   * {@link RuntimeEnvironment#wallClock()}.
   * </p>
   *
   * @param runtimeEnvironment the runtime environment, may be {@code null}: then the function
   *          raises the error "no runtime environment"
   * @return the {@code os.date} function
   *
   * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-os.date"> the Lua 5.3 Reference
   *      Manual entry for <code>os.date</code></a>
   */
  public static LuaFunction date(RuntimeEnvironment runtimeEnvironment) {
    return new Date(runtimeEnvironment);
  }

  /**
   * Returns the function {@code os.difftime}.
   *
   * <p>
   * The following is the corresponding entry from the Lua Reference Manual:
   * </p>
   *
   * <blockquote> {@code os.difftime (t2, t1)}
   *
   * <p>
   * Returns the difference, in seconds, from time {@code t1} to time {@code t2} (where the times
   * are values returned by {@code os.time}). In POSIX, Windows, and some other systems, this value
   * is exactly {@code t2}-{@code t1}.
   * </p>
   * </blockquote>
   *
   * @return the {@code os.difftime} function
   *
   * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-os.difftime"> the Lua 5.3
   *      Reference Manual entry for <code>os.difftime</code></a>
   */
  public static LuaFunction difftime() {
    return DIFFTIME;
  }

  /**
   * Returns a function {@code os.execute} that uses the runtime environment
   * {@code runtimeEnvironment}.
   *
   * <p>
   * The following is the corresponding entry from the Lua Reference Manual:
   * </p>
   *
   * <blockquote> {@code os.execute ([command])}
   *
   * <p>
   * This function is equivalent to the ISO C function {@code system}. It passes {@code command} to
   * be executed by an operating system shell. Its first result is <b>true</b> if the command
   * terminated successfully, or <b>nil</b> otherwise. After this first result the function returns
   * a string plus a number, as follows:
   * </p>
   * <ul>
   * <li><b>{@code "exit"}</b>: the command terminated normally; the following number is the exit
   * status of the command.</li>
   * <li><b>{@code "signal"}</b>: the command was terminated by a signal; the following number is
   * the signal that terminated the command.</li>
   * </ul>
   * <p>
   * When called without a {@code command}, {@code os.execute} returns a boolean that is <b>true</b>
   * if a shell is available.
   * </p>
   * </blockquote>
   *
   * <p>
   * Rembulan runs the command with {@link RuntimeEnvironment#execute(String)}. The system runtime
   * environment reports a command ended by a signal as {@code "exit"} with the status 128 + the
   * signal: the JVM doesn't tell the two apart.
   * </p>
   *
   * @param runtimeEnvironment the runtime environment, may be {@code null}: then the function
   *          raises the error "no runtime environment"
   * @return the {@code os.execute} function
   *
   * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-os.execute"> the Lua 5.3 Reference
   *      Manual entry for <code>os.execute</code></a>
   */
  public static LuaFunction execute(RuntimeEnvironment runtimeEnvironment) {
    return new Execute(runtimeEnvironment);
  }

  /**
   * Returns a function {@code os.exit} that uses the runtime environment
   * {@code runtimeEnvironment}.
   *
   * <p>
   * The following is the corresponding entry from the Lua Reference Manual:
   * </p>
   *
   * <blockquote> {@code os.exit ([code [, close]])}
   *
   * <p>
   * Calls the ISO C function {@code exit} to terminate the host program. If {@code code} is
   * <b>true</b>, the returned status is {@code EXIT_SUCCESS}; if code is <b>false</b>, the
   * returned status is {@code EXIT_FAILURE}; if code is a number, the returned status is this
   * number. The default value for code is <b>true</b>.
   * </p>
   *
   * <p>
   * If the optional second argument {@code close} is <b>true</b>, closes the Lua state before
   * exiting.
   * </p>
   * </blockquote>
   *
   * <p>
   * Rembulan ends the program with {@link RuntimeEnvironment#exit(int, boolean)}; if that returns,
   * {@code os.exit} returns no values.
   * </p>
   *
   * @param runtimeEnvironment the runtime environment, may be {@code null}: then the function
   *          raises the error "no runtime environment"
   * @return the {@code os.exit} function
   *
   * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-os.exit"> the Lua 5.3 Reference
   *      Manual entry for <code>os.exit</code></a>
   */
  public static LuaFunction exit(RuntimeEnvironment runtimeEnvironment) {
    return new Exit(runtimeEnvironment);
  }

  /**
   * Returns a function {@code os.getenv} that uses the runtime environment
   * {@code runtimeEnvironment}.
   *
   * <p>
   * The following is the corresponding entry from the Lua Reference Manual:
   * </p>
   *
   * <blockquote> {@code os.getenv (varname)}
   *
   * <p>
   * Returns the value of the process environment variable {@code varname}, or <b>nil</b> if the
   * variable is not defined.
   * </p>
   * </blockquote>
   *
   * <p>
   * Rembulan asks {@link RuntimeEnvironment#getEnv(String)}.
   * </p>
   *
   * @param runtimeEnvironment the runtime environment, may be {@code null}: then the function
   *          raises the error "no runtime environment"
   * @return the {@code os.getenv} function
   *
   * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-os.getenv"> the Lua 5.3 Reference
   *      Manual entry for <code>os.getenv</code></a>
   */
  public static LuaFunction getenv(RuntimeEnvironment runtimeEnvironment) {
    return new GetEnv(runtimeEnvironment);
  }

  /**
   * Returns a function {@code os.remove} that uses the runtime environment
   * {@code runtimeEnvironment}.
   *
   * <p>
   * The following is the corresponding entry from the Lua Reference Manual:
   * </p>
   *
   * <blockquote> {@code os.remove (filename)}
   *
   * <p>
   * Deletes the file (or empty directory, on POSIX systems) with the given name. If this function
   * fails, it returns <b>nil</b>, plus a string describing the error and the error code.
   * </p>
   * </blockquote>
   *
   * <p>
   * Rembulan looks the file up in the runtime environment's
   * {@link RuntimeEnvironment#fileSystem() file system}.
   * </p>
   *
   * @param runtimeEnvironment the runtime environment, may be {@code null}: then the function
   *          raises the error "no runtime environment"
   * @return the {@code os.remove} function
   *
   * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-os.remove"> the Lua 5.3 Reference
   *      Manual entry for <code>os.remove</code></a>
   */
  public static LuaFunction remove(RuntimeEnvironment runtimeEnvironment) {
    return new Remove(runtimeEnvironment);
  }

  /**
   * Returns a function {@code os.rename} that uses the runtime environment
   * {@code runtimeEnvironment}.
   *
   * <p>
   * The following is the corresponding entry from the Lua Reference Manual:
   * </p>
   *
   * <blockquote> {@code os.rename (oldname, newname)}
   *
   * <p>
   * Renames file or directory named {@code oldname} to {@code newname}. If this function fails, it
   * returns <b>nil</b>, plus a string describing the error and the error code.
   * </p>
   * </blockquote>
   *
   * <p>
   * Rembulan looks the files up in the runtime environment's
   * {@link RuntimeEnvironment#fileSystem() file system} and moves atomically, replacing an existing
   * file {@code newname} as the C function does on POSIX systems.
   * </p>
   *
   * @param runtimeEnvironment the runtime environment, may be {@code null}: then the function
   *          raises the error "no runtime environment"
   * @return the {@code os.rename} function
   *
   * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-os.rename"> the Lua 5.3 Reference
   *      Manual entry for <code>os.rename</code></a>
   */
  public static LuaFunction rename(RuntimeEnvironment runtimeEnvironment) {
    return new Rename(runtimeEnvironment);
  }

  /**
   * Returns the function {@code os.setlocale}.
   *
   * <p>
   * The following is the corresponding entry from the Lua Reference Manual:
   * </p>
   *
   * <blockquote> {@code os.setlocale (locale [, category])}
   *
   * <p>
   * Sets the current locale of the program. {@code locale} is a system-dependent string specifying
   * a locale; {@code category} is an optional string describing which category to change:
   * {@code "all"}, {@code "collate"}, {@code "ctype"}, {@code "monetary"}, {@code "numeric"}, or
   * {@code "time"}; the default category is {@code "all"}. The function returns the name of the new
   * locale, or <b>nil</b> if the request cannot be honored.
   * </p>
   *
   * <p>
   * If {@code locale} is the empty string, the current locale is set to an implementation-defined
   * native locale. If locale is the string {@code "C"}, the current locale is set to the standard C
   * locale.
   * </p>
   *
   * <p>
   * When called with <b>nil</b> as the first argument, this function only returns the name of the
   * current locale for the given category.
   * </p>
   *
   * <p>
   * This function may be not thread safe because of its reliance on C function {@code setlocale}.
   * </p>
   * </blockquote>
   *
   * <p>
   * Rembulan knows only the C locale: it returns {@code "C"} for {@code "C"}, {@code "POSIX"},
   * {@code ""} (the native locale, which is the C locale here) and a query, and <b>nil</b> for any
   * other locale.
   * </p>
   *
   * @return the {@code os.setlocale} function
   *
   * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-os.setlocale"> the Lua 5.3
   *      Reference Manual entry for <code>os.setlocale</code></a>
   */
  public static LuaFunction setlocale() {
    return SETLOCALE;
  }

  /**
   * Returns a function {@code os.time} that uses the runtime environment
   * {@code runtimeEnvironment}.
   *
   * <p>
   * The following is the corresponding entry from the Lua Reference Manual:
   * </p>
   *
   * <blockquote> {@code os.time ([table])}
   *
   * <p>
   * Returns the current time when called without arguments, or a time representing the local date
   * and time specified by the given {@code table}. This table must have fields {@code year},
   * {@code month}, and {@code day}, and may have fields {@code hour} (default is 12), {@code min}
   * (default is 0), {@code sec} (default is 0), and {@code isdst} (default is <b>nil</b>). Other
   * fields are ignored. For a description of these fields, see the {@code os.date} function.
   * </p>
   *
   * <p>
   * The values in these fields do not need to be inside their valid ranges. For instance, if
   * {@code sec} is -10, it means -10 seconds from the time specified by the other fields; if
   * {@code hour} is 1000, it means +1000 hours from the time specified by the other fields.
   * </p>
   *
   * <p>
   * The returned value is a number, whose meaning depends on your system. In POSIX, Windows, and
   * some other systems, this number counts the number of seconds since some given start time (the
   * "epoch"). In other systems, the meaning is not specified, and the number returned by
   * {@code time} can be used only as an argument to {@code os.date} and {@code os.difftime}.
   * </p>
   * </blockquote>
   *
   * <p>
   * Rembulan takes the current time and the local time zone from
   * {@link RuntimeEnvironment#wallClock()}.
   * </p>
   *
   * @param runtimeEnvironment the runtime environment, may be {@code null}: then the function
   *          raises the error "no runtime environment"
   * @return the {@code os.time} function
   *
   * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-os.time"> the Lua 5.3 Reference
   *      Manual entry for <code>os.time</code></a>
   */
  public static LuaFunction time(RuntimeEnvironment runtimeEnvironment) {
    return new Time(runtimeEnvironment);
  }

  /**
   * Returns a function {@code os.tmpname} that uses the runtime environment
   * {@code runtimeEnvironment}.
   *
   * <p>
   * The following is the corresponding entry from the Lua Reference Manual:
   * </p>
   *
   * <blockquote> {@code os.tmpname ()}
   *
   * <p>
   * Returns a string with a file name that can be used for a temporary file. The file must be
   * explicitly opened before its use and explicitly removed when no longer needed.
   * </p>
   *
   * <p>
   * On POSIX systems, this function also creates a file with that name, to avoid security risks.
   * (Someone else might create the file with wrong permissions in the time between getting the
   * name and creating the file.) You still have to open the file to use it and to remove it (even
   * if you do not use it).
   * </p>
   *
   * <p>
   * When possible, you may prefer to use {@code io.tmpfile}, which automatically removes the file
   * when the program ends.
   * </p>
   * </blockquote>
   *
   * <p>
   * Rembulan gets the file from {@link RuntimeEnvironment#tmpName()}.
   * </p>
   *
   * @param runtimeEnvironment the runtime environment, may be {@code null}: then the function
   *          raises the error "no runtime environment"
   * @return the {@code os.tmpname} function
   *
   * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-os.tmpname"> the Lua 5.3 Reference
   *      Manual entry for <code>os.tmpname</code></a>
   */
  public static LuaFunction tmpname(RuntimeEnvironment runtimeEnvironment) {
    return new TmpName(runtimeEnvironment);
  }

  private OsLib() {
    // not to be instantiated
  }

  /**
   * Installs the operating system library to the global environment {@code env} in the state
   * context {@code context}. The functions will use the runtime environment
   * {@code runtimeEnvironment}.
   *
   * <p>
   * If {@code env.package.loaded} is a table, adds the library table to it with the key
   * {@code "os"}, using raw access.
   * </p>
   *
   * @param context the state context, must not be {@code null}
   * @param env the global environment, must not be {@code null}
   * @param runtimeEnvironment the runtime environment, may be {@code null}
   *
   * @throws NullPointerException if {@code context} or {@code env} is {@code null}
   */
  public static void installInto(StateContext context, Table env,
      RuntimeEnvironment runtimeEnvironment) {
    Objects.requireNonNull(context);
    Objects.requireNonNull(env);

    Table t = context.newTable();

    t.rawset("clock", clock(runtimeEnvironment));
    t.rawset("date", date(runtimeEnvironment));
    t.rawset("difftime", difftime());
    t.rawset("execute", execute(runtimeEnvironment));
    t.rawset("exit", exit(runtimeEnvironment));
    t.rawset("getenv", getenv(runtimeEnvironment));
    t.rawset("remove", remove(runtimeEnvironment));
    t.rawset("rename", rename(runtimeEnvironment));
    t.rawset("setlocale", setlocale());
    t.rawset("time", time(runtimeEnvironment));
    t.rawset("tmpname", tmpname(runtimeEnvironment));

    ModuleLib.install(env, "os", t);
  }

  /**
   * Sets {@code buffer} to what {@code os.execute} returns for a command that ended with the exit
   * status {@code status}, as {@code luaL_execresult}: {@code true} only for the status 0, then
   * {@code "exit"} and the status. {@code file:close} returns the same for {@code io.popen}.
   */
  static void setExecuteResult(ReturnBuffer buffer, int status) {
    buffer.setTo(status == 0 ? Boolean.TRUE : null, EXIT, (long) status);
  }

  /** Returns {@code runtimeEnvironment}; raises an error if it is {@code null}. */
  private static RuntimeEnvironment checkEnvironment(RuntimeEnvironment runtimeEnvironment) {
    if (runtimeEnvironment == null) {
      throw new LuaRuntimeException("no runtime environment");
    }
    return runtimeEnvironment;
  }

  /** The file system of {@code runtimeEnvironment}; raises an error if there is none. */
  private static FileSystem fileSystem(RuntimeEnvironment runtimeEnvironment) {
    FileSystem fileSystem = checkEnvironment(runtimeEnvironment).fileSystem();
    if (fileSystem == null) {
      throw new LuaRuntimeException("no filesystem");
    }
    return fileSystem;
  }

  static class Clock extends AbstractFunction0 {

    private final RuntimeEnvironment runtimeEnvironment;

    public Clock(RuntimeEnvironment runtimeEnvironment) {
      this.runtimeEnvironment = runtimeEnvironment;
    }

    @Override
    public void invoke(ExecutionContext context) throws ResolvedControlThrowable {
      context.getReturnBuffer().setTo(checkEnvironment(runtimeEnvironment).getCpuTime());
    }

    @Override
    public void resume(ExecutionContext context, Object suspendedState)
        throws ResolvedControlThrowable {
      throw new NonsuspendableFunctionException(this.getClass());
    }

  }

  static class Date extends AbstractLibFunction {

    private static final ByteString DEFAULT_FORMAT = ByteString.constOf("%c");

    private final RuntimeEnvironment runtimeEnvironment;

    public Date(RuntimeEnvironment runtimeEnvironment) {
      this.runtimeEnvironment = runtimeEnvironment;
    }

    @Override
    protected String name() {
      return "date";
    }

    @Override
    protected void invoke(ExecutionContext context, ArgumentIterator args)
        throws ResolvedControlThrowable {
      ByteString format = args.nextOptionalString(DEFAULT_FORMAT);
      java.time.Clock clock = checkEnvironment(runtimeEnvironment).wallClock();
      long time = args.hasNext() && args.peek() != null
          ? args.nextInteger()
          : clock.instant().getEpochSecond();

      // one char per byte, so that the bytes around the conversions stay as they are
      String raw = format.toRawString();
      boolean utc = raw.startsWith("!");
      int start = utc ? 1 : 0;

      OsDate.Tm tm;
      try {
        tm = OsDate.toTm(time, clock.getZone(), utc);
      } catch (IllegalArgumentException ex) {
        throw new LuaRuntimeException(ex.getMessage());
      }

      // as C's strcmp: "*t" up to a zero byte
      if (raw.startsWith("*t", start)
          && (raw.length() == start + 2 || raw.charAt(start + 2) == '\0')) {
        Table result = context.newTable(0, 9);
        setAllFields(result, tm);
        context.getReturnBuffer().setTo(result);
        return;
      }

      StringBuilder out = new StringBuilder(raw.length() + 16);
      int i = start;
      while (i < raw.length()) {
        char c = raw.charAt(i);
        if (c != '%') {
          out.append(c);
          i++;
        } else {
          int end = OsDate.conversionEnd(raw, i + 1);
          if (end < 0) {
            // as Lua, the rest of the format (up to a zero byte: a C string)
            int nul = raw.indexOf('\0', i + 1);
            ByteString rest = format.substring(i + 1, nul < 0 ? raw.length() : nul);
            throw new BadArgumentException(1, name(),
                "invalid conversion specifier '%" + rest + "'");
          }
          OsDate.appendConversion(out, raw.charAt(end - 1), tm);
          i = end;
        }
      }
      context.getReturnBuffer().setTo(ByteString.fromRaw(out.toString()));
    }

  }

  /**
   * Sets the fields of {@code table} to the broken-down time {@code tm}, as Lua's
   * {@code setallfields}.
   */
  static void setAllFields(Table table, OsDate.Tm tm) {
    table.rawset("sec", (long) tm.sec());
    table.rawset("min", (long) tm.min());
    table.rawset("hour", (long) tm.hour());
    table.rawset("day", (long) tm.day());
    table.rawset("month", (long) tm.month());
    table.rawset("year", (long) tm.year());
    table.rawset("wday", (long) tm.wday() + 1);
    table.rawset("yday", (long) tm.yday());
    table.rawset("isdst", tm.isDst());
  }

  static class DiffTime extends AbstractLibFunction {

    @Override
    protected String name() {
      return "difftime";
    }

    @Override
    protected void invoke(ExecutionContext context, ArgumentIterator args)
        throws ResolvedControlThrowable {
      long t2 = args.nextInteger();
      long t1 = args.nextInteger();
      context.getReturnBuffer().setTo((double) t2 - (double) t1);
    }

  }

  static class Execute extends AbstractLibFunction {

    private final RuntimeEnvironment runtimeEnvironment;

    public Execute(RuntimeEnvironment runtimeEnvironment) {
      this.runtimeEnvironment = runtimeEnvironment;
    }

    @Override
    protected String name() {
      return "execute";
    }

    @Override
    protected void invoke(ExecutionContext context, ArgumentIterator args)
        throws ResolvedControlThrowable {
      ByteString command = args.nextOptionalString(null);
      int status;
      try {
        status = checkEnvironment(runtimeEnvironment).execute(command != null ? command.toString() : null);
      } catch (IOException ex) {
        IoErrors.setFailure(context.getReturnBuffer(), ex, null);
        return;
      }
      if (command == null) {
        context.getReturnBuffer().setTo(status != 0);
      } else {
        setExecuteResult(context.getReturnBuffer(), status);
      }
    }

  }

  static class Exit extends AbstractLibFunction {

    private final RuntimeEnvironment runtimeEnvironment;

    public Exit(RuntimeEnvironment runtimeEnvironment) {
      this.runtimeEnvironment = runtimeEnvironment;
    }

    @Override
    protected String name() {
      return "exit";
    }

    @Override
    protected void invoke(ExecutionContext context, ArgumentIterator args)
        throws ResolvedControlThrowable {
      int status;
      if (args.hasNext() && args.peek() instanceof Boolean) {
        status = (Boolean) args.nextAny() ? 0 : 1; // EXIT_SUCCESS, EXIT_FAILURE
      } else {
        status = (int) args.nextOptionalInteger(0);
      }
      boolean close = args.hasNext() && Conversions.booleanValueOf(args.nextAny());
      checkEnvironment(runtimeEnvironment).exit(status, close);
      context.getReturnBuffer().setTo();
    }

  }

  static class GetEnv extends AbstractLibFunction {

    private final RuntimeEnvironment runtimeEnvironment;

    public GetEnv(RuntimeEnvironment runtimeEnvironment) {
      this.runtimeEnvironment = runtimeEnvironment;
    }

    @Override
    protected String name() {
      return "getenv";
    }

    @Override
    protected void invoke(ExecutionContext context, ArgumentIterator args)
        throws ResolvedControlThrowable {
      ByteString name = args.nextString();
      String value = checkEnvironment(runtimeEnvironment).getEnv(name.toString());
      context.getReturnBuffer().setTo(value);
    }

  }

  static class Remove extends AbstractLibFunction {

    private final RuntimeEnvironment runtimeEnvironment;

    public Remove(RuntimeEnvironment runtimeEnvironment) {
      this.runtimeEnvironment = runtimeEnvironment;
    }

    @Override
    protected String name() {
      return "remove";
    }

    @Override
    protected void invoke(ExecutionContext context, ArgumentIterator args)
        throws ResolvedControlThrowable {
      String fileName = args.nextString().toString();
      FileSystem fileSystem = fileSystem(runtimeEnvironment);
      try {
        Files.delete(fileSystem.getPath(fileName));
        context.getReturnBuffer().setTo(true);
      } catch (Exception ex) {
        // as io.open: any failure of the file system, e.g. a name it refuses
        IoErrors.setFailure(context.getReturnBuffer(), ex, fileName);
      }
    }

  }

  static class Rename extends AbstractLibFunction {

    private final RuntimeEnvironment runtimeEnvironment;

    public Rename(RuntimeEnvironment runtimeEnvironment) {
      this.runtimeEnvironment = runtimeEnvironment;
    }

    @Override
    protected String name() {
      return "rename";
    }

    @Override
    protected void invoke(ExecutionContext context, ArgumentIterator args)
        throws ResolvedControlThrowable {
      String from = args.nextString().toString();
      String to = args.nextString().toString();
      FileSystem fileSystem = fileSystem(runtimeEnvironment);
      try {
        Files.move(fileSystem.getPath(from), fileSystem.getPath(to),
            StandardCopyOption.ATOMIC_MOVE);
        context.getReturnBuffer().setTo(true);
      } catch (Exception ex) {
        // as io.open: any failure of the file system; as Lua 5.3: without a file name
        IoErrors.setFailure(context.getReturnBuffer(), ex, null);
      }
    }

  }

  static class SetLocale extends AbstractLibFunction {

    @Override
    protected String name() {
      return "setlocale";
    }

    @Override
    protected void invoke(ExecutionContext context, ArgumentIterator args)
        throws ResolvedControlThrowable {
      ByteString locale = args.nextOptionalString(null);
      String category = args.nextOptionalString(CATEGORY_ALL).toString();
      if (!CATEGORIES.contains(category)) {
        throw new BadArgumentException(2, name(), "invalid option '" + category + "'");
      }
      String name = locale == null ? null : locale.toString();
      boolean known = name == null || name.equals("C") || name.equals("POSIX") || name.isEmpty();
      context.getReturnBuffer().setTo(known ? C_LOCALE : null);
    }

  }

  static class Time extends AbstractLibFunction {

    private final RuntimeEnvironment runtimeEnvironment;

    public Time(RuntimeEnvironment runtimeEnvironment) {
      this.runtimeEnvironment = runtimeEnvironment;
    }

    @Override
    protected String name() {
      return "time";
    }

    @Override
    protected void invoke(ExecutionContext context, ArgumentIterator args)
        throws ResolvedControlThrowable {
      java.time.Clock clock = checkEnvironment(runtimeEnvironment).wallClock();
      if (!args.hasNext() || args.peek() == null) {
        context.getReturnBuffer().setTo(clock.instant().getEpochSecond());
        return;
      }

      Table table = args.nextTable();
      // in Lua's order: a missing or bad field is reported in this order too
      long sec = field(table, "sec", 0);
      long min = field(table, "min", 0);
      long hour = field(table, "hour", 12);
      long day = field(table, "day", -1);
      long month = field(table, "month", -1);
      long year = field(table, "year", -1);
      Object isDstValue = table.rawget("isdst");
      Boolean isDst = isDstValue == null ? null : Conversions.booleanValueOf(isDstValue);

      ZonedDateTime result;
      try {
        result = OsDate.mktime(year, month, day, hour, min, sec, isDst, clock.getZone());
      } catch (IllegalArgumentException ex) {
        throw new LuaRuntimeException(ex.getMessage());
      }
      // as Lua 5.3.3 and later: the fields get the normalised values
      setAllFields(table, new OsDate.Tm(result, false));
      context.getReturnBuffer().setTo(result.toEpochSecond());
    }

    /**
     * The integer value of the field {@code key} of {@code table}, as Lua's {@code getfield};
     * {@code defaultValue} -1 means the field is required.
     */
    private static long field(Table table, String key, long defaultValue) {
      Object value = table.rawget(key);
      Long result = Conversions.integerValueOf(value);
      if (result == null) {
        if (value != null) {
          throw new LuaRuntimeException("field '" + key + "' is not an integer");
        }
        if (defaultValue < 0) {
          throw new LuaRuntimeException("field '" + key + "' missing in date table");
        }
        return defaultValue;
      }
      if (result < -OsDate.MAX_DATE_FIELD || result > OsDate.MAX_DATE_FIELD) {
        throw new LuaRuntimeException("field '" + key + "' is out-of-bound");
      }
      return result;
    }

  }

  static class TmpName extends AbstractLibFunction {

    private final RuntimeEnvironment runtimeEnvironment;

    public TmpName(RuntimeEnvironment runtimeEnvironment) {
      this.runtimeEnvironment = runtimeEnvironment;
    }

    @Override
    protected String name() {
      return "tmpname";
    }

    @Override
    protected void invoke(ExecutionContext context, ArgumentIterator args)
        throws ResolvedControlThrowable {
      String name;
      try {
        name = checkEnvironment(runtimeEnvironment).tmpName();
      } catch (IOException ex) {
        throw new LuaRuntimeException("unable to generate a unique filename");
      }
      context.getReturnBuffer().setTo(ByteString.of(name));
    }

  }

}
