package ch.scootnav.bridge;

/** In-memory state for optional non-nav TFT cards (notifications/music). Never persisted. */
final class DisplayState {
 static volatile boolean notifEnabled;
 static volatile boolean musicEnabled;
 static volatile boolean notifMessagingOnly = false;
 static volatile int notifSeconds = 5;

 static volatile Card notif;
 static volatile Card music;
 static volatile Card testNotif;
 static volatile Card testMusic;
 static volatile String lastNotifCaptured = "";
 static volatile int notifFilterMode = 0; // 0=all, 1=messaging, 2=allowlist
 static volatile java.util.Set<String> notifAllowPkgs = new java.util.HashSet<>();
 static volatile java.util.Set<String> notifSeenPkgs = new java.util.LinkedHashSet<>();

 static final class Card {
  final String line1;  // top/current road line
  final String line2;  // main road line
  final long at;       // epoch ms when captured
  final boolean playing;
  final String key;    // dedupe/id
  final int seconds;   // remaining seconds (music) or 0
  Card(String line2, long at, boolean playing, String key) { this("", line2, at, playing, key, 0); }
  Card(String line1, String line2, long at, boolean playing, String key, int seconds) {
   this.line1 = line1 == null ? "" : line1;
   this.line2 = line2 == null ? "" : line2;
   this.at = at; this.playing = playing; this.key = key; this.seconds = Math.max(0, seconds);
  }
 }

 static void clearNotif() { notif = null; }
 static void clearMusic() { music = null; }
 static void clearAll() { notif = null; music = null; testNotif = null; testMusic = null; }

 static void load(android.content.Context ctx) {
  android.content.SharedPreferences p = ctx.getSharedPreferences("g3", android.content.Context.MODE_PRIVATE);
  notifEnabled = p.getBoolean("mirror_notif", false);
  musicEnabled = p.getBoolean("mirror_music", false);
  // One-time migration: previous default was too strict and blocked real notifications.
  if (!p.getBoolean("notif_msg_only_migrated_v2", false)) {
   notifMessagingOnly = false;
   p.edit().putBoolean("mirror_notif_msg_only", false).putBoolean("notif_msg_only_migrated_v2", true).apply();
  } else {
   notifMessagingOnly = p.getBoolean("mirror_notif_msg_only", false);
  }
  notifFilterMode = p.getInt("notif_filter_mode", notifMessagingOnly ? 1 : 0);
  if (notifFilterMode != 1) notifFilterMode = 0;
  notifAllowPkgs = new java.util.HashSet<>(p.getStringSet("notif_allow_pkgs", java.util.Collections.emptySet()));
  notifSeenPkgs = new java.util.LinkedHashSet<>(p.getStringSet("notif_seen_pkgs", java.util.Collections.emptySet()));
  notifSeconds = clampSeconds(p.getInt("notif_seconds", 5));
  if (!notifEnabled) notif = null;
  if (!musicEnabled) music = null;
 }

 static int clampSeconds(int v) { return v < 2 ? 2 : (v > 15 ? 15 : v); }
}
