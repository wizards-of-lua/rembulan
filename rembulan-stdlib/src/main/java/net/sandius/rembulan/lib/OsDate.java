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

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.IsoFields;
import java.time.zone.ZoneOffsetTransition;
import java.time.zone.ZoneRules;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * The date and time conversions of {@code os.date} and {@code os.time}: {@code strftime} in the
 * C locale, {@code localtime}/{@code gmtime} and {@code mktime}, as glibc does them.
 */
final class OsDate {

  static final String NOT_REPRESENTABLE = "time result cannot be represented in this installation";

  /** Lua's {@code L_MAXDATEFIELD}: date fields beyond this are "out-of-bound". */
  static final long MAX_DATE_FIELD = Integer.MAX_VALUE / 2;

  private static final String[] DAY_NAMES = {
      "Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday" };

  private static final String[] MONTH_NAMES = {
      "January", "February", "March", "April", "May", "June",
      "July", "August", "September", "October", "November", "December" };

  /** The one-character conversions of C99 and POSIX (Lua's {@code L_STRFTIMEC99}). */
  private static final String OPTIONS_1 = "aAbBcCdDeFgGhHIjmMnprRStTuUVwWxXyYzZ%";

  /** The conversions allowed after {@code E} and after {@code O}. */
  private static final String OPTIONS_E = "cCxXyY";
  private static final String OPTIONS_O = "deHImMSuUVwWy";

  private OsDate() {
    // not to be instantiated
  }

  /** A broken-down time: a date and time in a zone, as {@code struct tm}. */
  static final class Tm {
    final ZonedDateTime dateTime;
    final boolean utc;

    Tm(ZonedDateTime dateTime, boolean utc) {
      this.dateTime = dateTime;
      this.utc = utc;
    }

    int year() { return dateTime.getYear(); }
    int month() { return dateTime.getMonthValue(); }
    int day() { return dateTime.getDayOfMonth(); }
    int hour() { return dateTime.getHour(); }
    int min() { return dateTime.getMinute(); }
    int sec() { return dateTime.getSecond(); }
    /** Day of the year, 1-366. */
    int yday() { return dateTime.getDayOfYear(); }
    /** Day of the week, 0-6, Sunday is 0 (as {@code tm_wday}). */
    int wday() { return dateTime.getDayOfWeek().getValue() % 7; }

    boolean isDst() {
      return !utc && dateTime.getZone().getRules().isDaylightSavings(dateTime.toInstant());
    }
  }

  /**
   * {@code localtime} ({@code utc == false}) or {@code gmtime} ({@code utc == true}).
   *
   * @throws IllegalArgumentException  if the time is beyond the supported range (the message
   *                                   is Lua's)
   */
  static Tm toTm(long time, ZoneId zone, boolean utc) {
    try {
      return new Tm(Instant.ofEpochSecond(time).atZone(utc ? ZoneOffset.UTC : zone), utc);
    } catch (DateTimeException ex) {
      throw new IllegalArgumentException(NOT_REPRESENTABLE);
    }
  }

  /**
   * Returns the index after the conversion specifier starting at {@code index} (just after
   * the {@code %}), or -1 if there is no valid one.
   */
  static int conversionEnd(String format, int index) {
    if (index >= format.length()) {
      return -1;
    }
    char c = format.charAt(index);
    if (c == 'E' || c == 'O') {
      if (index + 1 < format.length()
          && (c == 'E' ? OPTIONS_E : OPTIONS_O).indexOf(format.charAt(index + 1)) >= 0) {
        return index + 2;
      }
      return -1;
    }
    return OPTIONS_1.indexOf(c) >= 0 ? index + 1 : -1;
  }

  /**
   * Appends the conversion {@code conversion} (without {@code %} and without the modifiers
   * {@code E} and {@code O}, which change nothing in the C locale) of {@code tm} to {@code out}.
   */
  static void appendConversion(StringBuilder out, char conversion, Tm tm) {
    switch (conversion) {
      case 'a': out.append(DAY_NAMES[tm.wday()], 0, 3); break;
      case 'A': out.append(DAY_NAMES[tm.wday()]); break;
      case 'b':
      case 'h': out.append(MONTH_NAMES[tm.month() - 1], 0, 3); break;
      case 'B': out.append(MONTH_NAMES[tm.month() - 1]); break;
      case 'c':
        appendConversion(out, 'a', tm);
        out.append(' ');
        appendConversion(out, 'b', tm);
        out.append(' ');
        appendConversion(out, 'e', tm);
        out.append(' ');
        appendConversion(out, 'T', tm);
        out.append(' ');
        appendConversion(out, 'Y', tm);
        break;
      case 'C': out.append(Math.floorDiv(tm.year(), 100)); break;
      case 'd': twoDigits(out, tm.day(), '0'); break;
      case 'D':
      case 'x':
        appendConversion(out, 'm', tm);
        out.append('/');
        appendConversion(out, 'd', tm);
        out.append('/');
        appendConversion(out, 'y', tm);
        break;
      case 'e': twoDigits(out, tm.day(), ' '); break;
      case 'F':
        appendConversion(out, 'Y', tm);
        out.append('-');
        appendConversion(out, 'm', tm);
        out.append('-');
        appendConversion(out, 'd', tm);
        break;
      case 'g': twoDigits(out, Math.floorMod(isoYear(tm), 100), '0'); break;
      case 'G': out.append(isoYear(tm)); break;
      case 'H': twoDigits(out, tm.hour(), '0'); break;
      case 'I': twoDigits(out, hour12(tm), '0'); break;
      case 'j': threeDigits(out, tm.yday()); break;
      case 'm': twoDigits(out, tm.month(), '0'); break;
      case 'M': twoDigits(out, tm.min(), '0'); break;
      case 'n': out.append('\n'); break;
      case 'p': out.append(tm.hour() < 12 ? "AM" : "PM"); break;
      case 'r':
        appendConversion(out, 'I', tm);
        out.append(':');
        appendConversion(out, 'M', tm);
        out.append(':');
        appendConversion(out, 'S', tm);
        out.append(' ');
        appendConversion(out, 'p', tm);
        break;
      case 'R':
        appendConversion(out, 'H', tm);
        out.append(':');
        appendConversion(out, 'M', tm);
        break;
      case 'S': twoDigits(out, tm.sec(), '0'); break;
      case 't': out.append('\t'); break;
      case 'T':
      case 'X':
        appendConversion(out, 'H', tm);
        out.append(':');
        appendConversion(out, 'M', tm);
        out.append(':');
        appendConversion(out, 'S', tm);
        break;
      case 'u': out.append(tm.wday() == 0 ? 7 : tm.wday()); break;
      case 'U': twoDigits(out, (tm.yday() - 1 + 7 - tm.wday()) / 7, '0'); break;
      case 'V': twoDigits(out, tm.dateTime.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR), '0'); break;
      case 'w': out.append(tm.wday()); break;
      case 'W': twoDigits(out, (tm.yday() - 1 + 7 - (tm.wday() + 6) % 7) / 7, '0'); break;
      case 'y': twoDigits(out, Math.floorMod(tm.year(), 100), '0'); break;
      case 'Y': out.append(tm.year()); break;
      case 'z': appendOffset(out, tm.dateTime.getOffset().getTotalSeconds(), true); break;
      case 'Z': out.append(zoneAbbreviation(tm)); break;
      case '%': out.append('%'); break;
      default: throw new IllegalArgumentException("unknown conversion: " + conversion);
    }
  }

  private static int isoYear(Tm tm) {
    return tm.dateTime.get(IsoFields.WEEK_BASED_YEAR);
  }

  private static int hour12(Tm tm) {
    int h = tm.hour() % 12;
    return h == 0 ? 12 : h;
  }

  private static void twoDigits(StringBuilder out, int value, char pad) {
    if (value < 10) {
      out.append(pad);
    }
    out.append(value);
  }

  private static void threeDigits(StringBuilder out, int value) {
    if (value < 100) {
      out.append('0');
    }
    twoDigits(out, value, '0');
  }

  /**
   * {@code +hhmm} or {@code -hhmm} (seconds dropped); without minutes if {@code withMinutes} is
   * false and they are 0.
   */
  private static void appendOffset(StringBuilder out, int offsetSeconds, boolean withMinutes) {
    out.append(offsetSeconds < 0 ? '-' : '+');
    int minutes = Math.abs(offsetSeconds) / 60;
    twoDigits(out, minutes / 60, '0');
    if (withMinutes || minutes % 60 != 0) {
      twoDigits(out, minutes % 60, '0');
    }
  }

  /**
   * The zone's abbreviation as the tz database has it: "GMT" for UTC ({@code gmtime}),
   * "CET", "EDT", ..., or the offset ("-03", "+0530") where there is no name. The names come
   * from the JDK's locale data (US English), so they may differ between JDKs and from the tz
   * database's (Java 8 calls America/Sao_Paulo "BRT", later JDKs have no name: "-03").
   */
  private static String zoneAbbreviation(Tm tm) {
    if (tm.utc) {
      return "GMT";
    }
    ZoneId zone = tm.dateTime.getZone();
    if (zone instanceof ZoneOffset) {
      if (((ZoneOffset) zone).getTotalSeconds() == 0) {
        return "UTC";
      }
    } else {
      String name =
          TimeZone.getTimeZone(zone).getDisplayName(tm.isDst(), TimeZone.SHORT, Locale.US);
      if (!name.startsWith("GMT+") && !name.startsWith("GMT-")) {
        return name;
      }
    }
    StringBuilder out = new StringBuilder();
    appendOffset(out, tm.dateTime.getOffset().getTotalSeconds(), false);
    return out.toString();
  }

  /**
   * {@code mktime}: the time of the given local date and time fields in {@code zone}, fields
   * out of their ranges carried over into the next larger field. {@code isDst} is
   * {@code null} (unknown: in a gap the time moves forward, in an overlap the earlier
   * offset is taken), or the daylight saving state in which the fields are read, also
   * when the zone is in the other state then.
   *
   * @throws IllegalArgumentException  if the result is beyond the supported range (the
   *                                   message is Lua's)
   */
  static ZonedDateTime mktime(long year, long month, long day, long hour, long min, long sec,
      Boolean isDst, ZoneId zone) {
    try {
      LocalDateTime local = LocalDate.of(Math.toIntExact(year), 1, 1)
          .plusMonths(month - 1)
          .plusDays(day - 1)
          .atStartOfDay()
          .plusSeconds(hour * 3600 + min * 60 + sec);
      ZonedDateTime result;
      if (isDst == null) {
        result = ZonedDateTime.ofLocal(local, zone, null);
      } else {
        ZoneOffset offset = offsetFor(local, isDst, zone.getRules());
        result = local.atOffset(offset).atZoneSameInstant(zone);
      }
      result.toEpochSecond();
      return result;
    } catch (DateTimeException | ArithmeticException ex) {
      throw new IllegalArgumentException(NOT_REPRESENTABLE);
    }
  }

  private static ZoneOffset offsetFor(LocalDateTime local, boolean isDst, ZoneRules rules) {
    List<ZoneOffset> valid = rules.getValidOffsets(local);
    for (ZoneOffset offset : valid) {
      if (rules.isDaylightSavings(local.toInstant(offset)) == isDst) {
        return offset;
      }
    }
    Instant near = local.toInstant(rules.getOffset(local));
    if (rules.isDaylightSavings(near) == isDst) {
      return rules.getOffset(near);
    }
    if (!isDst) {
      return rules.getStandardOffset(near);
    }
    // the zone's daylight saving offset next to this time; one hour more if it has none
    ZoneOffsetTransition previous = rules.previousTransition(near);
    if (previous != null && rules.isDaylightSavings(previous.getInstant().minusSeconds(1))) {
      return previous.getOffsetBefore();
    }
    ZoneOffsetTransition next = rules.nextTransition(near);
    if (next != null && rules.isDaylightSavings(next.getInstant())) {
      return next.getOffsetAfter();
    }
    return ZoneOffset.ofTotalSeconds(rules.getStandardOffset(near).getTotalSeconds() + 3600);
  }

}
