package ch.scootnav.bridge;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Language-independent numeric helpers. Distances come from a number plus a unit symbol,
 * never from translated words, so Croatian, French, Congolese or any other Maps locale works.
 */
public final class Guidance {

 private static final Pattern DISTANCE = Pattern.compile(
  "(?<![\\p{L}\\d])([0-9]+(?:[.,][0-9]+)?)\\s*(km|mi|ft|yd|m|км|м|миль|фут)\\b",
  Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

 private static final Pattern DURATION = Pattern.compile(
  "(?<![\\p{L}\\d.,])([0-9]+)\\s*(hours?|hrs?|h|std\\.?|godz\\.?|heures?|h\\.|horas?|ore|minutes?|mins?|min|minutos?|minuten?|minuti|seconds?|secs?|sek\\.?|secondes?|segundos?|secondi|s)\\b",
  Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

 /** Normalize Arabic-Indic / Persian digits and decimal separators before parsing. */
 static String normalizeDigits(String text) {
  if (text == null) return null;
  StringBuilder b = new StringBuilder(text.length());
  for (int i = 0; i < text.length(); i++) {
   char c = text.charAt(i);
   if (c >= '\u0660' && c <= '\u0669') c = (char) ('0' + c - '\u0660');
   else if (c >= '\u06F0' && c <= '\u06F9') c = (char) ('0' + c - '\u06F0');
   else if (c >= '\u0966' && c <= '\u096F') c = (char) ('0' + c - '\u0966');
   b.append(c);
  }
  return b.toString();
 }

 public static Double meters(String text) {
  if (text == null) return null;
  Matcher m = DISTANCE.matcher(normalizeDigits(text.replace('\u00A0', ' ')));
  if (!m.find()) return null;
  if (m.group(1).matches(".*[.,][0-9]{3}$")) return null; // ambiguous thousands separator
  double n;
  try { n = Double.parseDouble(m.group(1).replace(',', '.')); } catch (NumberFormatException e) { return null; }
  String unit = m.group(2).toLowerCase(Locale.ROOT);
  double factor;
  switch (unit) {
   case "km": case "км": factor = 1000; break;
   case "mi": case "миль": factor = 1609.344; break;
   case "ft": case "фут": factor = 0.3048; break;
   case "yd": factor = 0.9144; break;
   default: factor = 1; break;
  }
  double meters = n * factor;
  return Double.isFinite(meters) && meters >= 0 && meters <= Integer.MAX_VALUE ? meters : null;
 }

 public static Integer seconds(String text) {
  if (text == null) return null;
  Matcher m = DURATION.matcher(normalizeDigits(text.replace('\u00A0', ' ')));
  long total = 0;
  boolean found = false;
  while (m.find()) {
   String unit = m.group(2).toLowerCase(Locale.ROOT);
   int factor = unit.startsWith("h") || unit.startsWith("std") || unit.startsWith("godz") ? 3600
    : unit.startsWith("min") || unit.startsWith("minut") || unit.startsWith("minutos") || unit.startsWith("minuti") ? 60
    : unit.startsWith("s") && !unit.startsWith("std") ? 1 : 1;
   int value;
   try { value = Integer.parseInt(m.group(1)); } catch (NumberFormatException e) { return null; }
   if (value > 10000) return null;
   total += (long) value * factor;
   if (total > Integer.MAX_VALUE) return null;
   found = true;
  }
  return found ? (int) total : null;
 }

 /** Convert OpenDash/KTM semantic class IDs into Ninebot NaviState, never pass IDs through. */
 public static int ninebotIcon(int label) {
  switch (label) {
   case 2: return 9;
   case 3: case 4: return 8;
   case 5: case 6: case 14: case 16: case 18: return 5;
   case 7: return 3;
   case 8: return 7;
   case 10: case 11: case 15: case 17: case 19: return 4;
   case 12: return 2;
   case 13: return 6;
   case 21: return 15;
   default:
    if (label >= 26 && label <= 41) return 11;
    if (label >= 42 && label <= 57) return 12;
    return -1;
  }
 }

 private Guidance() {}
}
