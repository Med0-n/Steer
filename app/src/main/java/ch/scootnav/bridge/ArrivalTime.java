package ch.scootnav.bridge;

import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds any clock time (HH:MM) in the notification status line and turns it into seconds
 * remaining. No "ETA"/"arrival"/"Dolazak" keyword is needed, so every Maps language works.
 */
final class ArrivalTime {
 private static final Pattern CLOCK = Pattern.compile(
  "(?<![\\d])([0-9]{1,2})([:.])([0-9]{2})(?:\\s*(am|pm|a\\.m\\.|p\\.m\\.))?",
  Pattern.CASE_INSENSITIVE);

 static Integer seconds(String text, long now, TimeZone zone) {
  if (text == null || zone == null) return null;
  Matcher m = CLOCK.matcher(Guidance.normalizeDigits(text.replace('\u00A0', ' ')));
  if (!m.find()) return null;
  int hour = Integer.parseInt(m.group(1));
  int minute = Integer.parseInt(m.group(3));
  String ampm = m.group(4);
  // A dot only counts as a clock separator when the digits are not a decimal distance: "12.45 km".
  if (".".equals(m.group(2))) {
   String after = text.substring(m.end()).replaceFirst("^\\s+", "");
   if (after.matches("(?iu)^(?:km|mi|ft|yd|m)\\b.*")) return null;
  }
  if (minute > 59) return null;
  if (ampm != null) {
   if (hour < 1 || hour > 12) return null;
   hour = hour % 12 + (ampm.toLowerCase(Locale.ROOT).startsWith("p") ? 12 : 0);
  } else if (hour > 23) return null;

  Calendar arrival = Calendar.getInstance(zone);
  arrival.setTimeInMillis(now);
  arrival.setLenient(false);
  arrival.set(Calendar.HOUR_OF_DAY, hour);
  arrival.set(Calendar.MINUTE, minute);
  arrival.set(Calendar.SECOND, 0);
  arrival.set(Calendar.MILLISECOND, 0);
  try {
   long delta = arrival.getTimeInMillis() - now;
   // Maps publishes only HH:mm: the current arrival minute is approximately zero, not tomorrow.
   if (delta < 0 && delta > -60_000) return 0;
   if (delta < 0) {
    arrival.add(Calendar.DAY_OF_MONTH, 1);
    delta = arrival.getTimeInMillis() - now;
   }
   // A stale clock from the past must not become a nearly 24-hour route with no date.
   if (delta < 0 || delta > 12L * 60 * 60 * 1000) return null;
   return (int) ((delta + 999) / 1000);
  } catch (IllegalArgumentException invalidLocalTime) { return null; }
 }

 private ArrivalTime() {}
}
