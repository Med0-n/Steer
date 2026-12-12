package ch.scootnav.bridge;

import java.util.Map;

/** Provider-neutral snapshot of one navigation notification. No language-specific assumptions. */
final class NavData {
 final Map<String, String> text;
 final int progress;
 final int progressMax;
 final long postTime;

 NavData(Map<String, String> text, int progress, int progressMax, long postTime) {
  this.text = text;
  this.progress = progress;
  this.progressMax = progressMax;
  this.postTime = postTime;
 }

 String text(String key) {
  String value = text.get(key);
  return value == null ? "" : value;
 }
}
