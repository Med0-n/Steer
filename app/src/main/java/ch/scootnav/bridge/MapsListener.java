package ch.scootnav.bridge;

import android.app.Notification;
import android.content.ComponentName;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

/**
 * Reads live navigation notifications from registered navigation providers.
 * Optionally reads media/notification metadata for TFT display cards (no content stored/uploaded).
 */
public final class MapsListener extends NotificationListenerService {
 private IconModel classifier;
 private final Handler handler = new Handler(Looper.getMainLooper());
 private long removedAt;
 private String routeKey;

 private final Runnable poll = new Runnable() {
  public void run() {
   if (!MapsState.listenerReady) return;
   DisplayState.load(MapsListener.this);
   refresh();
   refreshMedia();
   handler.postDelayed(this, 1000);
  }
 };

 @Override public void onListenerConnected() {
  MapsState.listenerReady = true;
  DisplayState.load(this);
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
  DisplayState.clearAll();
  closeModel();
 }

 @Override public void onDestroy() {
  MapsState.listenerReady = false;
  handler.removeCallbacksAndMessages(null);
  MapsState.clear("Maps service stopped.");
  DisplayState.clearAll();
  closeModel();
  super.onDestroy();
 }

 private void closeModel() { if (classifier != null) { classifier.close(); classifier = null; } }

 @Override public void onNotificationPosted(StatusBarNotification n) {
  if (n == null) return;
  if (Adapters.handles(n.getPackageName())) handler.post(this::refresh);
  if (DisplayState.notifEnabled && !Adapters.handles(n.getPackageName())) captureNotif(n);
  if (DisplayState.musicEnabled && isMediaNotification(n)) handler.post(this::refreshMedia);
 }

 @Override public void onNotificationRemoved(StatusBarNotification n) {
  if (n == null) return;
  if (Adapters.handles(n.getPackageName())) {
   if (n.getKey().equals(routeKey)) {
    removedAt = System.currentTimeMillis();
    handler.postDelayed(this::refresh, 1250);
   }
  }
  if (DisplayState.musicEnabled) handler.post(this::refreshMedia);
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

 // ── Optional notification/music cards (no message content) ───────────────

 private void captureNotif(StatusBarNotification n) {
  try {
   if (!DisplayState.notifEnabled || n == null) return;
   String pkg = n.getPackageName();
   if (pkg == null || pkg.equals(getPackageName()) || Adapters.handles(pkg)) return;
   if ("android".equals(pkg) || "com.android.systemui".equals(pkg)) return;
   Notification note = n.getNotification();
   if (note == null) return;
   if ((note.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
   // Respect DND: skip non-call notifications when interruptions are limited.
   try {
    android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
    if (nm != null && nm.getCurrentInterruptionFilter() != android.app.NotificationManager.INTERRUPTION_FILTER_ALL
      && !Notification.CATEGORY_CALL.equals(note.category)) return;
   } catch (Exception ignored) {}
   String category = note.category;
   if (Notification.CATEGORY_TRANSPORT.equals(category)) return;
   if (Notification.CATEGORY_PROGRESS.equals(category) || Notification.CATEGORY_SERVICE.equals(category)
    || Notification.CATEGORY_STATUS.equals(category) || Notification.CATEGORY_RECOMMENDATION.equals(category)) return;
   boolean messaging = Notification.CATEGORY_MESSAGE.equals(category)
    || Notification.CATEGORY_CALL.equals(category)
    || Notification.CATEGORY_EMAIL.equals(category)
    || Notification.CATEGORY_SOCIAL.equals(category)
    || Notification.CATEGORY_EVENT.equals(category);
   if (!messaging && (note.flags & Notification.FLAG_ONGOING_EVENT) != 0) return;
   int mode = DisplayState.notifFilterMode;
   if (mode == 1 && !messaging) return;
   Bundle ex = note.extras;
   String title = clean(ex == null ? null : ex.getCharSequence("android.title"));
   String conv = clean(ex == null ? null : ex.getCharSequence("android.conversationTitle"));
   String sender = !isEmpty(conv) ? conv : title;
   String app = appName(pkg);
   String appShort = shortApp(app);
   String who = !isEmpty(sender) ? sender : app;
   if (isEmpty(who) && isEmpty(appShort)) return;
   String line1 = !isEmpty(appShort) ? appShort : "NOTIF";
   String line2 = !isEmpty(who) ? who : line1;
   line1 = clipRoad(line1);
   line2 = clipRoad(line2);
   if (line2 == null) return;
   String key = n.getKey() + "|" + line1 + "|" + line2;
   DisplayState.Card prev = DisplayState.notif;
   if (prev != null && key.equals(prev.key) && System.currentTimeMillis() - prev.at < 60000) return;
   DisplayState.notif = new DisplayState.Card(line1, line2, System.currentTimeMillis(), false, key, 0);
   DisplayState.lastNotifCaptured = line1 + ": " + line2;
   ConnectService.log("Notif captured for display: " + line1 + " / " + line2);
  } catch (Exception ignored) {}
 }

 private void refreshMedia() {
  try {
   if (!DisplayState.musicEnabled || !MapsState.listenerReady) { DisplayState.clearMusic(); return; }
   MediaSessionManager msm = (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
   if (msm == null) { DisplayState.clearMusic(); return; }
   ComponentName cn = new ComponentName(this, MapsListener.class);
   List<MediaController> controllers = msm.getActiveSessions(cn);
   MediaController best = null;
   boolean bestPlaying = false;
   if (controllers != null) for (MediaController c : controllers) {
    if (c == null || c.getPackageName() == null) continue;
    if (Adapters.handles(c.getPackageName()) || getPackageName().equals(c.getPackageName())) continue;
    PlaybackState ps = c.getPlaybackState();
    boolean playing = ps != null && (ps.getState() == PlaybackState.STATE_PLAYING || ps.getState() == PlaybackState.STATE_BUFFERING);
    if (best == null || (playing && !bestPlaying)) { best = c; bestPlaying = playing; }
   }
   if (best == null) { DisplayState.clearMusic(); return; }
   MediaMetadata md = best.getMetadata();
   String title = md == null ? null : clean(md.getText(MediaMetadata.METADATA_KEY_TITLE));
   String artist = md == null ? null : clean(md.getText(MediaMetadata.METADATA_KEY_ARTIST));
   String app = appName(best.getPackageName());
   String line2 = musicRoad(app, artist, title);
   if (line2 == null) { DisplayState.clearMusic(); return; }
   String line1 = clipRoad(!isEmpty(app) ? shortApp(app) : "MUSIC");
   if (line1 == null) line1 = "MUSIC";
   int remainSec = 0;
   try {
    long duration = md == null ? -1 : md.getLong(MediaMetadata.METADATA_KEY_DURATION);
    PlaybackState ps = best.getPlaybackState();
    long pos = ps == null ? -1 : ps.getPosition();
    if (duration > 0 && pos >= 0) {
     long rem = duration - pos;
     if (ps != null && ps.getState() == PlaybackState.STATE_PLAYING && ps.getPlaybackSpeed() > 0) {
      long delta = System.currentTimeMillis() - ps.getLastPositionUpdateTime();
      if (delta > 0) rem -= (long) (delta * ps.getPlaybackSpeed());
     }
     if (rem < 0) rem = 0;
     remainSec = (int) Math.min(Integer.MAX_VALUE / 1000, (rem + 500) / 1000);
    }
   } catch (Exception ignored) {}
   DisplayState.music = new DisplayState.Card(line1, line2, System.currentTimeMillis(), bestPlaying, best.getPackageName() + "|" + title, remainSec);
  } catch (SecurityException ignored) {
   DisplayState.clearMusic();
  } catch (Exception ignored) {}
 }

 private static boolean isMediaNotification(StatusBarNotification n) {
  if (n == null || n.getNotification() == null) return false;
  if (Notification.CATEGORY_TRANSPORT.equals(n.getNotification().category)) return true;
  Bundle ex = n.getNotification().extras;
  return ex != null && ex.get("android.mediaSession") != null;
 }

 private String musicRoad(String app, String artist, String title) {
  String main = !isEmpty(title) ? cleanMusic(title) : null;
  String sub = !isEmpty(artist) ? cleanMusic(artist) : null;
  if (main == null && sub == null) return null;
  String label;
  if (main == null) label = sub;
  else if (sub == null) label = main;
  else {
   String both = main + " - " + sub;
   label = both.length() <= 38 ? both : main;
  }
  return clipRoad(label);
 }

 private static String cleanMusic(String s) {
  if (s == null) return null;
  String v = s;
  v = v.replaceAll("(?i)\\s*[\\[(](official[^\\])]*|lyrics?[^\\])]*|\\bhd\\b|\\b4k\\b|audio only|music video|visuali[sz]er|remaster(ed)?[^\\])]*)[\\])]", "");
  v = v.replaceAll("\\s+", " ").trim();
  return v.isEmpty() ? s.trim() : v;
 }

 private String appName(String pkg) {
  try {
   PackageManager pm = getPackageManager();
   ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
   CharSequence l = pm.getApplicationLabel(ai);
   return l == null ? "" : clean(l.toString());
  } catch (Exception e) {
   if (pkg == null) return "";
   int dot = pkg.lastIndexOf('.');
   return dot >= 0 ? pkg.substring(dot + 1) : pkg;
  }
 }

 private static String shortApp(String app) {
  if (app == null) return "";
  String a = app.trim();
  String lower = a.toLowerCase(java.util.Locale.ROOT);
  if (lower.contains("whatsapp")) return "WA";
  if (lower.equals("messages") || lower.contains("google messages") || lower.equals("sms") || lower.equals("mms")) return "SMS";
  if (lower.contains("telegram")) return "TG";
  if (lower.contains("instagram")) return "IG";
  if (lower.contains("messenger")) return "MSG";
  if (lower.contains("signal")) return "Signal";
  if (lower.contains("snapchat")) return "Snap";
  if (lower.contains("discord")) return "Discord";
  if (lower.contains("tiktok")) return "TikTok";
  if (lower.contains("gmail")) return "Gmail";
  if (lower.contains("outlook")) return "Mail";
  if (lower.contains("phone") || lower.contains("appel") || lower.contains("dialer")) return "Call";
  return a.length() <= 8 ? a : a.substring(0, 8).trim();
 }

 private static String clipRoad(String value) {
  if (value == null) return null;
  String v = value.replace('\n', ' ').replace('\r', ' ').replaceAll("\\s+", " ").trim();
  if (v.isEmpty()) return null;
  v = v.replace('\u00B7', '-').replace('\u2022', '-').replace('\u2026', '.').replace("\u00B7", "-");
  if (v.length() > 38) v = v.substring(0, 38).trim();
  return v;
 }

 private static String clean(CharSequence value) {
  return value == null ? "" : value.toString().replace('\u00A0', ' ').replaceAll("[\\s\\u200e\\u200f]+", " ").trim();
 }
 private static boolean isEmpty(String s) { return s == null || s.trim().isEmpty(); }

 private void rememberNotifPackage(String pkg) {
  try {
   if (pkg == null || pkg.isEmpty()) return;
   synchronized (DisplayState.class) {
    if (DisplayState.notifSeenPkgs.contains(pkg)) return;
    java.util.LinkedHashSet<String> next = new java.util.LinkedHashSet<>(DisplayState.notifSeenPkgs);
    next.add(pkg);
    while (next.size() > 12) { String first = next.iterator().next(); next.remove(first); }
    DisplayState.notifSeenPkgs = next;
    getSharedPreferences("g3", MODE_PRIVATE).edit().putStringSet("notif_seen_pkgs", new java.util.HashSet<>(next)).apply();
   }
  } catch (Exception ignored) {}
 }
}
