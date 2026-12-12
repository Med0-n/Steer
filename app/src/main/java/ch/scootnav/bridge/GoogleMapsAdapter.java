package ch.scootnav.bridge;

import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Google Maps adapter.
 *
 * Sources, in order of reliability:
 * 1. maneuver bitmap -> TFLite model (language-independent),
 * 2. distance = first number+unit in the title / android.shortCriticalText,
 * 3. route progress = android.progressMax - android.progress (metres),
 * 4. remaining time = duration or any HH:MM clock in subText.
 *
 * Text keywords are only a last-resort cross-check; no language is required.
 */
final class GoogleMapsAdapter implements MapsAdapter {
 static final String PKG = "com.google.android.apps.maps";

 private static final Pattern SEPARATOR = Pattern.compile("^[\\s·•|:–—-]+");
 private static final Pattern SEPARATOR_SPLIT = Pattern.compile("\\s*[·•|]\\s*");

 @Override public String id() { return "google-maps"; }
 @Override public String packageName() { return PKG; }

 @Override public MapsNotification.Result parse(NavData data, IconModel.Result model, long now, TimeZone zone) {
  String title = MapsNotification.clean(data.text(MapsNotification.TITLE));
  String bigTitle = MapsNotification.clean(data.text(MapsNotification.BIG_TITLE));
  String text = MapsNotification.clean(data.text(MapsNotification.TEXT));
  String bigText = MapsNotification.clean(data.text(MapsNotification.BIG_TEXT));
  String lines = MapsNotification.clean(data.text(MapsNotification.LINES));
  String shortText = MapsNotification.clean(data.text(MapsNotification.SHORT));
  String sub = MapsNotification.clean(data.text(MapsNotification.SUB));
  String summary = MapsNotification.clean(data.text(MapsNotification.SUMMARY));
  String info = MapsNotification.clean(data.text(MapsNotification.INFO));

  Integer step = null;
  String instruction = "";
  for (String value : new String[]{title, bigTitle, lines, text, bigText}) {
   if (value.isEmpty()) continue;
   if (step == null) {
    Double meters = Guidance.meters(value);
    if (meters != null) step = bounded(meters);
   }
   String withoutDistance = stripFirstDistance(value);
   if (withoutDistance.length() > instruction.length()) instruction = withoutDistance;
  }
  if (step == null && !shortText.isEmpty()) {
   Double meters = Guidance.meters(shortText);
   if (meters != null) step = bounded(meters);
  }

  // ── Direction: model first, multilingual text only as a safe cross-check ──
  int icon = model == null ? -1 : model.icon;
  float confidence = model == null ? 0 : model.score;
  boolean textDirection = false;
  Integer textIcon = textDirection(instruction);
  if (textIcon != null) {
   icon = textIcon;
   confidence = 1f;
   textDirection = true;
  }
  // Ninebot has no "straight through roundabout" code; default roundabouts to the
  // right-hand glyph (code 11). The mirrored left glyph (12) is wrong for FR/EU and
  // was also triggered by model misclassification on "tout droit au rond-point".
  if (icon == 12) icon = 11;

  boolean immediate = false;
  if (step == null && icon >= 0) { step = 0; immediate = true; } // instruction without a measured distance

  // ── Remaining time (duration first, then any clock) ──
  Integer seconds = null;
  for (String value : new String[]{sub, summary, info}) {
   if (seconds != null) break;
   seconds = Guidance.seconds(value);
  }
  boolean estimated = false;
  if (seconds == null) {
   for (String value : new String[]{sub, summary, info}) {
    if (seconds != null) break;
    seconds = ArrivalTime.seconds(value, now, zone);
    if (seconds != null) estimated = true;
   }
  }

  // ── Remaining distance: explicit status text first, then route progress ──
  Integer remaining = null;
  boolean fromProgress = false;
  for (String value : new String[]{sub, summary, info}) {
   Double meters = Guidance.meters(value);
   if (meters != null && (step == null || meters >= step)) { remaining = bounded(meters); break; }
  }
  // Maps publishes progress/progressMax but not the unit, so the scale is
  // confirmed against the ETA: the first factor that yields a plausible
  // scooter speed wins. No ETA means the largest (metre) scale is used.
  int rawRemaining = data.progressMax > 0 && data.progress >= 0
   ? Math.max(0, data.progressMax - Math.min(data.progress, data.progressMax)) : -1;
  if (remaining == null && rawRemaining > 0 && rawRemaining <= 50_000_000) {
   for (int factor : new int[]{1, 10, 100, 1000}) {
    int candidate = (int) Math.round(rawRemaining / (double) factor);
    if (candidate < (step == null ? 0 : step)) continue;
    if (candidate > 500_000) continue;
    if (!plausible(candidate, seconds)) continue;
    remaining = candidate;
    fromProgress = true;
    break;
   }
  }

  String road = roadFromInstruction(instruction);
  boolean departure = startsWithDeparture(instruction);
  return new MapsNotification.Result(step, remaining, seconds, icon, confidence, textDirection, road,
   estimated, immediate, departure, fromProgress);
 }

 // ── Distances ────────────────────────────────────────────────────────────

 /** Remove the first number+unit occurrence ("230 m", "1.2 km"), not road numbers like NH-44. */
 static String stripFirstDistance(String value) {
  Matcher m = Pattern.compile("(?<![\\p{L}\\d])[0-9]+(?:[.,][0-9]+)?\\s*(?:km|mi|ft|yd|m|км|м|миль|фут)\\b",
   Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(Guidance.normalizeDigits(value.replace('\u00A0', ' ')));
  if (!m.find()) return value.trim();
  String out = value.substring(0, m.start()) + " " + value.substring(m.end());
  out = SEPARATOR.matcher(out.trim()).replaceFirst("");
  return out.replaceAll("\\s{2,}", " ").trim();
 }

 private static Integer bounded(Double value) {
  return value != null && Double.isFinite(value) && value >= 0 && value <= Integer.MAX_VALUE
   ? (int) Math.round(value) : null;
 }

 private static boolean plausible(int meters, Integer seconds) {
  if (seconds == null || seconds < 60) return true; // clock rounding dominates on the last minute
  double mps = meters / (double) seconds;
  return mps >= 0.3 && mps <= 15; // 1 .. 54 km/h: rejects wrong distance scales
 }

 // ── Road name without a language dictionary ──────────────────────────────

 /**
  * The instruction starts with the maneuver, the road name is the later proper noun:
  * "Skrenite ulijevo u 22/5/50/Rue des Moulins" -> "22/5/50/Rue des Moulins".
  * Works for Latin/Cyrillic scripts and for road numbers; returns "" when unsure.
  */
 static String roadFromInstruction(String instruction) {
  if (instruction == null || instruction.isEmpty()) return "";
  String[] tokens = instruction.split("\\s+");
  boolean sawLowercase = false;
  int start = -1;
  for (int i = 0; i < tokens.length; i++) {
   String token = tokens[i].replaceAll("^[\\p{Punct}«»„“”\"']+|[\\p{Punct}«»„“”\"']+$", "");
   if (token.isEmpty()) continue;
   char first = token.charAt(0);
   boolean capitalized = Character.isUpperCase(first);
   boolean hasDigit = token.chars().anyMatch(Character::isDigit);
   boolean hasLetter = token.chars().anyMatch(Character::isLetter);
   if (i > 0 && sawLowercase && hasLetter && (capitalized || hasDigit)) { start = i; break; }
   if (Character.isLowerCase(first)) sawLowercase = true;
  }
  if (start < 0) return "";
  StringBuilder road = new StringBuilder();
  for (int i = start; i < tokens.length; i++) {
   if (road.length() > 0) road.append(' ');
   road.append(tokens[i]);
  }
  return road.toString().replaceAll("[\\p{Punct}]+$", "").trim();
 }

 // ── Multilingual text fallback (never required for Google Maps) ──────────

 private static final String LEFT = "(?:left|links|gauche|izquierda|sinistra|lijevo|ulijevo|esquerda|esquerra|balra|vlevo|w lewo|wlewo|linksaf)";
 private static final String RIGHT = "(?:right|rechts|droite|derecha|destra|desno|udesno|direita|dreta|jobbra|vpravo|w prawo|wprawo|rechtsaf)";

 /** Returns a Ninebot icon only for an unambiguous instruction phrase; otherwise null. */
 static Integer textDirection(String instruction) {
  if (instruction == null || instruction.isEmpty()) return null;
  String t = stripAfterRoadConnector(instruction).toLowerCase(Locale.ROOT);
  if (t.matches(".*\\b(?:arrive|arrived|arriv[ée]|angekommen|llegado|arrivato|stigao|cilj)\\b.*")) return 15;
  if (matches(t, "roundabout|rotary|rond[ -]point|carrefour giratoire|kreisverkehr|rotonda|glorieta|kružni tok|rotonde")) return 11;
  if (matches(t, "u-turn|u turn|uturn|demi-tour|wenden|cambio de sentido|inversione|polukružno|keer om")) return 8;
  boolean left = matches(t, LEFT);
  boolean right = matches(t, RIGHT);
  if (matches(t, "sharp|hard|scharf|serr[ée]|prononc[ée]|cerrada|brusca|secco|stretico|oštro")) {
   if (left) return 6;
   if (right) return 7;
  }
  if (matches(t, "slight|slightly|soft|bear|keep|leicht|l[ée]ger|l[ée]g[èe]re|ligero|leggermente|blago|lagano|houd")) {
   if (left) return 4;
   if (right) return 5;
  }
  if (left) return 2;
  if (right) return 3;
  if (matches(t, "straight|continue|proceed|head|geradeaus|tout droit|recto|dritto|ravno|nastavite|rechte? door|prossiga")) return 9;
  return null;
 }

 private static boolean matches(String text, String pattern) {
  return Pattern.compile("(?<![\\p{L}])(?:" + pattern + ")(?![\\p{L}])", Pattern.UNICODE_CASE).matcher(text).find();
 }

 private static String stripAfterRoadConnector(String value) {
  Matcher m = Pattern.compile(
   "\\b(?:onto|on|towards?|into|toward|auf|in richtung|sur|dans|vers|en|hacia|su|in|verso|u|na|prema|po|via|rue|road|street|avenue|boulevard|calle|straße|strada)\\b.*",
   Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(value);
  return m.find() ? value.substring(0, m.start()) : value;
 }

 private static boolean startsWithDeparture(String instruction) {
  if (instruction == null) return false;
  String t = instruction.toLowerCase(Locale.ROOT);
  return t.startsWith("head ") || t.startsWith("start ") || t.startsWith("depart") || t.startsWith("fahren sie")
   || t.startsWith("krenite") || t.startsWith("direction");
 }
}
