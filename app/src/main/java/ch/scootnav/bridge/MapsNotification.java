package ch.scootnav.bridge;

import java.util.Locale;

/** Provider-independent parsed result plus the conversion to the dashboard sample. */
final class MapsNotification {
 static final int PLACEHOLDER_METERS = 1_337_000;

 static final String TITLE = "android.title";
 static final String BIG_TITLE = "android.title.big";
 static final String TEXT = "android.text";
 static final String BIG_TEXT = "android.bigText";
 static final String LINES = "android.textLines";
 static final String SUB = "android.subText";
 static final String SUMMARY = "android.summaryText";
 static final String INFO = "android.infoText";
 static final String SHORT = "android.shortCriticalText";

 static final String[] FIELDS = {TITLE, BIG_TITLE, TEXT, BIG_TEXT, LINES, SUB, SUMMARY, INFO, SHORT};

 static final class Result {
  final Integer step, remaining, seconds;
  final int icon;
  final float confidence;
  final boolean textDirection, secondsEstimated, stepImmediate, departure, remainingFromProgress;
  final String road;

  Result(Integer step, Integer remaining, Integer seconds, int icon, float confidence,
         boolean textDirection, String road, boolean estimated, boolean immediate,
         boolean departure, boolean remainingFromProgress) {
   this.step = step;
   this.remaining = remaining;
   this.seconds = seconds;
   this.icon = icon;
   this.confidence = confidence;
   this.textDirection = textDirection;
   this.road = road;
   this.secondsEstimated = estimated;
   this.stepImmediate = immediate;
   this.departure = departure;
   this.remainingFromProgress = remainingFromProgress;
  }

  boolean candidate() { return step != null || icon >= 0; }
  boolean distancePlaceholder() { return remaining == null; }
  int displayRemaining() { return distancePlaceholder() ? PLACEHOLDER_METERS : remaining; }

  MapsState.Sample sample(long now) {
   if (step == null || seconds == null) return null;
   MapsState.Sample s = new MapsState.Sample(step, displayRemaining(), seconds, icon, confidence, road, now, distancePlaceholder());
   return s.valid() ? s : null;
  }

  String status() {
   String turn = departure ? "Depart / continue" : icon == 3 ? "right" : icon == 2 ? "left" : icon == 9 ? "straight"
    : icon < 0 ? "direction missing" : "Arrow " + icon;
   String preview = "Maps: " + turn
    + (step == null ? " · turn distance missing" : stepImmediate ? " · now" : " · " + step + " m")
    + (seconds == null ? "" : " · " + (secondsEstimated ? "approx. " : "") + (int) Math.ceil(seconds / 60.0) + " min remaining")
    + (distancePlaceholder() ? " · remaining distance unknown" : " · " + Math.round(remaining / 1000f) + " km remaining");
   if (step == null || seconds == null) return preview + " · No screen update sent.";
   if (icon < 0 || confidence < .85f) return preview + " · Arrow not recognized reliably. No update sent.";
   if (displayRemaining() < step) return preview + " · Inconsistent distances. No update sent.";
   return preview + " · " + (textDirection ? "Direction from instruction text." : "Model score " + Math.round(confidence * 100) + " %.");
  }
 }

 static String clean(String value) {
  return value == null ? "" : value.replace('\u00A0', ' ').replaceAll("[\\s\\u200e\\u200f]+", " ").trim();
 }

 private MapsNotification() {}
}
