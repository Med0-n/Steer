package ch.scootnav.bridge;

import android.app.Notification;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TimeZone;

/**
 * Reads live navigation notifications from the providers registered in {@link Adapters}.
 * Only the navigation notification is parsed; no other app content is stored.
 */
public final class MapsListener extends NotificationListenerService {
 private IconModel classifier;
 private final Handler handler = new Handler(Looper.getMainLooper());
 private long removedAt;
 private String routeKey;

 private final Runnable poll = new Runnable() {
  public void run() {
   if (!MapsState.listenerReady) return;
   refresh();
   handler.postDelayed(this, 1000);
  }
 };

 @Override public void onListenerConnected() {
  MapsState.listenerReady = true;
  closeModel();
  try { classifier = new IconModel(this); }
  catch (Exception ignored) { MapsState.clear("Arrow model not loaded."); }
  handler.removeCallbacks(poll);
  handler.post(poll);
 }

 @Override public void onListenerDisconnected() {
  MapsState.listenerReady = false;
  handler.removeCallbacks(poll);
  MapsState.clear("Notification access disconnected.");
  closeModel();
 }

 @Override public void onDestroy() {
  MapsState.listenerReady = false;
  handler.removeCallbacksAndMessages(null);
  MapsState.clear("Maps service stopped.");
  closeModel();
  super.onDestroy();
 }

 private void closeModel() { if (classifier != null) { classifier.close(); classifier = null; } }

 @Override public void onNotificationPosted(StatusBarNotification n) {
  if (Adapters.handles(n.getPackageName())) handler.post(this::refresh);
 }

 @Override public void onNotificationRemoved(StatusBarNotification n) {
  if (!Adapters.handles(n.getPackageName())) return;
  if (n.getKey().equals(routeKey)) {
   removedAt = System.currentTimeMillis();
   handler.postDelayed(this::refresh, 1250);
  }
 }

 private void refresh() {
  try {
   StatusBarNotification[] list = getActiveNotifications();
   StatusBarNotification best = null, fallback = null;
   if (list != null) for (StatusBarNotification n : list) {
    MapsAdapter adapter = Adapters.forPackage(n.getPackageName());
    if (adapter == null) continue;
    Notification note = n.getNotification();
    if (!isLiveGuidance(note)) continue;
    if (fallback == null || n.getPostTime() > fallback.getPostTime()) fallback = n;
    boolean isRoute = n.getKey().equals(routeKey)
     || adapter.parse(navData(n), new IconModel.Result(-1, 0), System.currentTimeMillis(), TimeZone.getDefault()).candidate();
    if (isRoute && (best == null || n.getPostTime() > best.getPostTime())) best = n;
   }

   if (best == null) {
    if (fallback != null) {
     Notification pending = fallback.getNotification();
     Map<String, String> raw = fields(pending.extras);
     MapsAdapter adapter = Adapters.forPackage(fallback.getPackageName());
     MapsNotification.Result parsed = adapter.parse(navData(fallback), new IconModel.Result(-1, 0), System.currentTimeMillis(), TimeZone.getDefault());
     diagnostic(adapter, pending, raw, parsed, new IconModel.Result(-1, 0));
    }
    if (removedAt == 0 || System.currentTimeMillis() - removedAt >= 1200) {
     routeKey = null;
     MapsState.clear("Google Maps navigation finished or not started yet.");
    }
    return;
   }

   removedAt = 0;
   Notification note = best.getNotification();
   MapsAdapter adapter = Adapters.forPackage(best.getPackageName());
   NavData data = navData(best);
   if (adapter.parse(data, new IconModel.Result(-1, 0), System.currentTimeMillis(), TimeZone.getDefault()).candidate()) {
    routeKey = best.getKey();
   }
   IconModel.Result model = classifier == null ? new IconModel.Result(-1, 0) : classifier.classify(this, note.getLargeIcon());
   MapsNotification.Result result = adapter.parse(data, model, System.currentTimeMillis(), TimeZone.getDefault());
   diagnostic(adapter, note, data.text, result, model);

   MapsState.provider = adapter.id();
   MapsState.current = result.sample(System.currentTimeMillis());
   MapsState.status = result.status();
  } catch (Exception e) {
   MapsState.clear("Cannot read Maps notifications.");
  }
 }

 private static boolean isLiveGuidance(Notification note) {
  return (note.flags & Notification.FLAG_ONGOING_EVENT) != 0
   || Notification.CATEGORY_NAVIGATION.equals(note.category);
 }

 private static NavData navData(StatusBarNotification n) {
  Notification note = n.getNotification();
  Bundle extras = note.extras;
  int progress = extras == null ? -1 : extras.getInt("android.progress", -1);
  int progressMax = extras == null ? -1 : extras.getInt("android.progressMax", -1);
  return new NavData(fields(extras), progress, progressMax, n.getPostTime());
 }

 private static Map<String, String> fields(Bundle extras) {
  Map<String, String> out = new LinkedHashMap<>();
  if (extras == null) return out;
  for (String key : MapsNotification.FIELDS) {
   CharSequence value;
   if (MapsNotification.LINES.equals(key)) {
    CharSequence[] lines = extras.getCharSequenceArray(key);
    StringBuilder text = new StringBuilder();
    if (lines != null) for (CharSequence line : lines) if (line != null) {
     if (text.length() > 0) text.append('\n');
     text.append(line);
    }
    value = text;
   } else value = extras.getCharSequence(key);
   if (value != null) {
    String text = value.toString();
    out.put(key, text.substring(0, Math.min(text.length(), 2048)));
   }
  }
  return out;
 }

 private void diagnostic(MapsAdapter adapter, Notification note, Map<String, String> fields,
                         MapsNotification.Result result, IconModel.Result model) {
  try {
   JSONObject report = new JSONObject();
   report.put("app", "Steer Android 1.0");
   report.put("provider", adapter.id());
   report.put("package", adapter.packageName());
   report.put("capturedAt", System.currentTimeMillis());
   report.put("textFields", new JSONObject(fields));
   report.put("progress", note.extras.getInt("android.progress", -1));
   report.put("progressMax", note.extras.getInt("android.progressMax", -1));
   report.put("largeIconPresent", note.getLargeIcon() != null);
   report.put("modelIcon", model.icon);
   report.put("modelScore", model.score);
   report.put("modelInputMode", model.inputMode);
   report.put("directionSource", result.departure ? "departureInstruction"
    : result.textDirection ? "instructionText" : "iconModel");
   report.put("parsedIcon", result.icon);
   report.put("stepMeters", result.step == null ? JSONObject.NULL : result.step);
   report.put("parsedRoad", result.road);
   report.put("remainingMeters", result.remaining == null ? JSONObject.NULL : result.remaining);
   report.put("remainingSource", result.remainingFromProgress ? "routeProgress" : result.remaining == null ? "unknown" : "statusText");
   report.put("remainingSeconds", result.seconds == null ? JSONObject.NULL : result.seconds);
   report.put("remainingSecondsSource", result.seconds == null ? "unknown" : result.secondsEstimated ? "arrivalClock" : "relativeDuration");
   report.put("timeZone", TimeZone.getDefault().getID());
   report.put("displayRemainingMeters", result.displayRemaining());
   report.put("displayRemainingSource", result.distancePlaceholder() ? "placeholder" : result.remainingFromProgress ? "routeProgress" : "maps");
   report.put("displayEligible", result.sample(System.currentTimeMillis()) != null);
   MapsState.diagnostic = report.toString(2);
  } catch (Exception ignored) {}
 }
}
