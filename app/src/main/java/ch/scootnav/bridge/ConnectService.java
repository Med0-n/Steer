package ch.scootnav.bridge;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Base64;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Connected-device foreground service. It only reads telemetry and writes the display
 * navigation stream; there is no vehicle setting command in this class.
 */
public final class ConnectService extends Service {
 static final int IDLE = 0, CONNECTING = 1, PAIRING = 2, CONNECTED = 3, NAVIGATING = 4, ERROR = 5;

 static volatile ConnectService instance;
 static volatile int state = IDLE;
 static volatile String status = "Not connected.";
 static volatile boolean connected, armed = true, manualActive, autoReconnect = true;
 static volatile String manualStatus = "Manual send inactive.", deviceName = "";
 static volatile String lastAddress = "", lastName = "";
 static volatile NinebotClient.Telemetry telemetry = null;
 static volatile long telemetryAt = 0;

 private static final StringBuilder LOG = new StringBuilder();
 static synchronized void log(String value) {
  String clean = value.replaceAll("(?i)[0-9a-f]{32,}", "[removed]");
  LOG.append(new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(new Date())).append(' ').append(clean).append('\n');
  if (LOG.length() > 28000) LOG.delete(0, LOG.indexOf("\n", LOG.length() - 24000) + 1);
 }
 static synchronized String logs() { return LOG.toString(); }

 static void arm(boolean value) {
  if (armed == value) return;
  armed = value;
  log("Maps auto " + (value ? "on" : "off"));
  ConnectService current = instance;
  if (value && current != null) current.useMaps();
 }

 private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
 private final Handler main = new Handler(Looper.getMainLooper());
 private volatile BleWire wire;
 private volatile NinebotClient client;
 private NavigationLoop navigation;
 private final ManualSender manual = new ManualSender();
 private volatile boolean closing;
 private boolean connecting;
 private long testUntil, wakeRenewAt, nextTelemetryAt;
 private PowerManager.WakeLock wake;
 private int reconnectAttempts;
 private boolean reconnectScheduled;
 private long overlayShownAt;
 private String overlayKey;

 @Override public void onCreate() {
  super.onCreate();
  instance = this;
  loadLast();
  DisplayState.load(this);
  NotificationManager manager = getSystemService(NotificationManager.class);
  manager.createNotificationChannel(new NotificationChannel("steer", "Steer", NotificationManager.IMPORTANCE_LOW));
  PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
   PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
  Intent quit = new Intent(this, ConnectService.class).setAction("disconnect");
  PendingIntent stop = PendingIntent.getService(this, 1, quit, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
  Notification note = new Notification.Builder(this, "steer")
   .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
   .setContentTitle("Steer")
   .setContentText("Listener active")
   .setContentIntent(open).setOngoing(true)
   .addAction(new Notification.Action.Builder(null, "Disconnect", stop).build()).build();
  if (Build.VERSION.SDK_INT >= 29) startForeground(11, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
  else startForeground(11, note);
  wake = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "steer:navigation");
  wake.setReferenceCounted(false);
  worker.scheduleWithFixedDelay(this::tick, 1000, 1000, TimeUnit.MILLISECONDS);
 }

 @Override public int onStartCommand(Intent intent, int flags, int id) {
  if (intent == null) {
   if (lastAddress.isEmpty()) { stopSelf(); return START_NOT_STICKY; }
   connectAsync(lastAddress, lastName, false, true);
   return START_STICKY;
  }
  String action = intent.getAction();
  if ("disconnect".equals(action)) { disconnect(); return START_NOT_STICKY; }
  if ("connect".equals(action)) {
   if (connecting || connected || closing) return START_NOT_STICKY;
   autoReconnect = true;
   reconnectAttempts = 0;
   connectAsync(intent.getStringExtra("address"), intent.getStringExtra("name"), intent.getBooleanExtra("force", false), true);
  }
  return START_NOT_STICKY;
 }

 private void connectAsync(String address, String name, boolean force, boolean resetAttempts) {
  if (connecting || connected || closing) return;
  connecting = true;
  worker.execute(() -> connect(address, name, force, resetAttempts));
 }

 private void connect(String address, String name, boolean force, boolean resetAttempts) {
  if (closing) { connecting = false; return; }
  if (resetAttempts) reconnectAttempts = 0;
  deviceName = name == null ? "" : name;
  lastAddress = address == null ? "" : address;
  lastName = deviceName;
  state = CONNECTING;
  status = "Connecting…";
  overlayShownAt = 0;
  overlayKey = null;
  try {
   getSharedPreferences("g3", MODE_PRIVATE).edit().putString("device", address).putString("name", name).apply();
   String stored = getSharedPreferences("g3", MODE_PRIVATE).getString("pair:" + address, null);
   byte[] key = force || stored == null ? null : Base64.decode(stored, Base64.NO_WRAP);
   try { open(address, name, key); }
   catch (Exception first) {
    if (key == null || closing) throw first;
    log("Saved pairing failed. New GATT session for Power-button pairing.");
    if (wire != null) wire.close();
    open(address, name, null);
   }
   if (closing) return;
   connected = true;
   reconnectAttempts = 0;
   state = CONNECTED;
   status = "Connected · Maps auto " + (armed ? "ready" : "off");
   log(status);
   final NinebotClient session = client;
   navigation = new NavigationLoop(new NavigationLoop.Display() {
    public void start() throws Exception { session.startNavigation(); }
    public void update(MapsState.Sample s, int total) throws Exception { session.guidance(s, total); }
    public void stop() throws Exception { session.stopNavigation(); }
   });
  } catch (Exception e) {
   if (!closing) { state = ERROR; status = "Connection failed: " + message(e); log(status); }
   if (!closing && autoReconnect && !lastAddress.isEmpty()) {
    // Scooter off at startup or mid-ride: keep trying quietly with backoff.
    status = "Scooter unavailable · retrying…";
    connecting = false;
    scheduleReconnect();
    return;
   }
   finish();
  } finally { connecting = false; }
 }

 private void open(String address, String name, byte[] key) throws Exception {
  if (closing) throw new InterruptedException();
  BluetoothAdapter adapter = ((BluetoothManager) getSystemService(BLUETOOTH_SERVICE)).getAdapter();
  if (adapter == null || !adapter.isEnabled()) throw new IllegalStateException("Turn Bluetooth on.");
  status = "Connecting GATT…";
  log(status);
  wire = new BleWire(this, adapter.getRemoteDevice(address));
  if (closing) { wire.close(); throw new InterruptedException(); }
  wire.open();
  log("GATT ready · Nordic UART · MTU negotiated.");
  client = new NinebotClient(wire, s -> {
   if (s.startsWith("Pairing: press")) state = PAIRING;
   if (!s.startsWith("TX ") && !s.startsWith("RX ")) status = s;
   log(s);
  });
  client.authenticate(name, key, password -> {
   if (!closing) getSharedPreferences("g3", MODE_PRIVATE).edit()
    .putString("pair:" + address, Base64.encodeToString(password, Base64.NO_WRAP)).apply();
  });
 }

 private void tick() {
  if (closing || !connected || client == null || navigation == null) return;
  try {
   client.pump();
   long now = System.currentTimeMillis();
   if ((now / 1000) % 2 == 0) DisplayState.load(this);
   if (manual.active()) {
    manual.tick(navigation, now, SystemClock.elapsedRealtime());
    manualActive = manual.active();
    manualStatus = manual.status(SystemClock.elapsedRealtime());
    if (!manualActive) { log("Manual send finished."); arm(true); }
   } else if (testUntil != 0) {
    if (now >= testUntil) { testUntil = 0; navigation.stop(); log("Screen test finished."); }
    else navigation.tick(true, true, new MapsState.Sample(100, 300, 120, 2, 1, "TEST", now), now);
   } else {
    tickDisplay(now);
   }
   if (now >= nextTelemetryAt) {
    try { telemetry = client.telemetry(); telemetryAt = now; } catch (Exception ignored) {}
    // Slower when idle to save battery; faster while navigation is active.
    nextTelemetryAt = now + (armed ? 5000 : 10000);
   }
   boolean active = navigation.active() || overlayActive();
   if (manualActive) state = NAVIGATING;
   else if (active) state = NAVIGATING;
   else if (connected) state = CONNECTED;
   status = manualActive ? manualStatus
    : navigation.active() && navValid(now) ? "Navigation active on the TFT."
    : overlayActive() ? overlayStatus()
    : !armed ? "Connected · GPS paused."
    : "Connected · waiting for Google Maps.";
   if (navigation.active() || manualActive) {
    if (!wake.isHeld() || now - wakeRenewAt >= 60000) { wake.acquire(10 * 60 * 1000L); wakeRenewAt = now; }
   } else if (wake.isHeld()) wake.release();
  } catch (Exception e) {
   lostConnection(e);
  }
 }

 private boolean navValid(long now) {
  MapsState.Sample s = MapsState.current;
  return armed && MapsState.listenerReady && s != null && s.valid() && now >= s.observedAt && now - s.observedAt < 6000;
 }

 private boolean overlayActive() { return overlayShownAt > 0 && overlayKey != null; }

 private String overlayStatus() {
  DisplayState.Card n = DisplayState.notif;
  if (DisplayState.notifEnabled && n != null && overlayKey != null && overlayKey.startsWith("n:")) return "Notification on display.";
  return "Music on display.";
 }

 private void tickDisplay(long now) throws Exception {
  if (navValid(now)) {
   overlayShownAt = 0;
   overlayKey = null;
   navigation.tick(true, true, MapsState.current, now);
   return;
  }

  // If user paused GPS auto mode, don't show optional overlay cards either.
  if (!armed) {
   overlayShownAt = 0;
   overlayKey = null;
   navigation.stop();
   return;
  }

  // Manual test overlay (from advanced screen)
  DisplayState.Card tn = DisplayState.testNotif;
  if (tn != null) {
   long age = now - tn.at;
   if (age >= 0 && age < 6000) {
    String key = "tn:" + tn.key;
    if (!key.equals(overlayKey)) { overlayKey = key; overlayShownAt = now; log("Display: test notification card."); }
    sendOverlay(tn.line1, tn.line2, 9 * 60, 15, 9900, now);
    return;
   }
   DisplayState.testNotif = null;
  }
  DisplayState.Card tm = DisplayState.testMusic;
  if (tm != null) {
   long age = now - tm.at;
   if (age >= 0 && age < 8000) {
    String key = "tm:" + tm.key;
    if (!key.equals(overlayKey)) { overlayKey = key; overlayShownAt = now; log("Display: test music card."); }
    sendOverlay(tm.line1, tm.line2, 8 * 60, 8, 8800, now);
    return;
   }
   DisplayState.testMusic = null;
  }

  // P2: notification, only when nav inactive, for configured seconds.
  if (DisplayState.notifEnabled) {
   DisplayState.Card n = DisplayState.notif;
   if (n != null) {
    long age = now - n.at;
    long window = DisplayState.clampSeconds(DisplayState.notifSeconds) * 1000L;
    String key = "n:" + n.key;
    if (age >= 0 && age < window) {
     if (!key.equals(overlayKey)) { overlayKey = key; overlayShownAt = now; log("Display: notification card."); }
     sendOverlay(n.line1, n.line2, 9 * 60, 15, 9900, now);
     return;
    }
   }
  }

  // P3: music while playing/available, nav inactive.
  if (DisplayState.musicEnabled) {
   DisplayState.Card m = DisplayState.music;
   if (m != null && m.playing) {
    String key = "m:" + m.key + ":" + m.line2;
    if (!key.equals(overlayKey)) { overlayKey = key; overlayShownAt = now; log("Display: music card."); }
    sendOverlay(m.line1, m.line2, 8 * 60, 8, 8800, now);
    return;
   }
  }

  overlayShownAt = 0;
  overlayKey = null;
  navigation.stop();
 }

 private void sendOverlay(String line1, String line2, int seconds, int icon, int stepMeters, long now) throws Exception {
  // Neutral synthetic card: distinct icon + visible placeholder distance/time.
  // Keep distance/time coherent to avoid TFT showing 0 min.
  int sec = Math.max(0, seconds);
  int remain = Math.max(stepMeters, stepMeters); // keep remaining == step for consistency
  MapsState.Sample card = new MapsState.Sample(stepMeters, remain, sec, icon, 1f,
   line2 == null ? "" : line2, now, true, line1 == null ? "" : line1);
  navigation.tick(true, true, card, now);
 }

 private void lostConnection(Exception e) {
  log("Connection lost: " + message(e));
  state = ERROR;
  status = "Connection lost · reconnecting…";
  try { if (navigation != null) navigation.stop(); } catch (Exception ignored) {}
  overlayShownAt = 0;
  overlayKey = null;
  connected = false;
  manualActive = false;
  manualStatus = "Manual send inactive.";
  BleWire current = wire;
  if (current != null) current.close();
  if (wake != null && wake.isHeld()) wake.release();
  client = null;
  connecting = false;
  if (autoReconnect && !closing && !lastAddress.isEmpty()) scheduleReconnect();
  else finish();
 }

 private void scheduleReconnect() {
  if (reconnectScheduled || closing) return;
  if (reconnectAttempts >= 20) {
   log("Reconnect stopped after 20 attempts. Open Steer or power the scooter to retry.");
   state = IDLE;
   status = "Not connected.";
   finish();
   return;
  }
  reconnectScheduled = true;
  long delay = Math.min(90000, 5000L << Math.min(reconnectAttempts, 5));
  reconnectAttempts++;
  log("Reconnect attempt " + reconnectAttempts + " in " + (delay / 1000) + " s.");
  worker.schedule(() -> {
   reconnectScheduled = false;
   if (!connected && !closing) {
    connecting = true;
    connect(lastAddress, lastName, false, false);
   }
  }, delay, TimeUnit.MILLISECONDS);
 }

 void displayTest() {
  if (!connected || closing) { log("Connect to the scooter first."); return; }
  worker.execute(() -> {
   try {
    if (closing) return;
    manual.clear();
    manualActive = false;
    navigation.stop();
    testUntil = System.currentTimeMillis() + 15000;
    log("Synthetic screen test: left arrow, 100 m, 15 s.");
   } catch (Exception e) { log("Screen test failed: " + message(e)); }
  });
 }

 void testNotifOverlay() {
  if (!connected || closing) { log("Connect to the scooter first."); return; }
  DisplayState.testMusic = null;
  DisplayState.testNotif = new DisplayState.Card("WA", "Test notif", System.currentTimeMillis(), false, "test-notif-" + System.currentTimeMillis(), 0);
  log("Test notification overlay requested.");
 }

 void testMusicOverlay() {
  if (!connected || closing) { log("Connect to the scooter first."); return; }
  DisplayState.testNotif = null;
  DisplayState.testMusic = new DisplayState.Card("MUSIC", "Test track - Artist", System.currentTimeMillis(), true, "test-music-" + System.currentTimeMillis(), 0);
  log("Test music overlay requested.");
 }

 void stopNavigation() { arm(false); }

 void startManual(ManualSender.Config config) {
  if (!connected || closing) { log("Connect to the scooter first."); return; }
  arm(false);
  worker.execute(() -> {
   if (closing) return;
   try {
    testUntil = 0;
    manual.stop(navigation);
    manual.start(config, SystemClock.elapsedRealtime());
    manual.tick(navigation, System.currentTimeMillis(), SystemClock.elapsedRealtime());
    manualActive = true;
    state = NAVIGATING;
    manualStatus = manual.status(SystemClock.elapsedRealtime());
    status = manualStatus;
    log("Manual send started · " + (config.repeat ? "continuous" : "once") + " · duration " + config.duration + " s.");
   } catch (Exception e) {
    manual.clear();
    manualActive = false;
    manualStatus = "Manual send failed: " + message(e);
    log(manualStatus);
    try { navigation.stop(); } catch (Exception ignored) {}
    finish();
   }
  });
 }

 void stopManual() {
  if (closing) return;
  worker.execute(() -> {
   if (!manual.active()) return;
   try {
    manual.stop(navigation);
    manualActive = false;
    manualStatus = manual.status(0);
    log("Manual send stopped.");
    arm(true);
   } catch (Exception e) { log("Manual stop not confirmed: " + message(e)); finish(); }
  });
 }

 private void useMaps() {
  if (closing) return;
  state = CONNECTED;
  worker.execute(() -> {
   if (!manual.active()) return;
   try {
    manual.stop(navigation);
    manualActive = false;
    manualStatus = manual.status(0);
    log("Manual send finished; resuming Maps auto.");
   } catch (Exception e) { log("Mode switch failed: " + message(e)); finish(); }
  });
 }

 void disconnect() {
  autoReconnect = false;
  if (closing) return;
  closing = true;
  if (!connected) {
   if (wire != null) wire.close();
   finish();
   return;
  }
  main.postDelayed(this::finish, 4500);
  worker.execute(() -> {
   try { if (navigation != null) navigation.stop(); }
   catch (Exception e) { log("Navigation stop not confirmed: " + message(e)); }
   finally { finish(); }
  });
 }

 private void finish() {
  closing = true;
  connected = false;
  overlayShownAt = 0;
  overlayKey = null;
  manualActive = false;
  manualStatus = "Manual send inactive.";
  if (state != ERROR) { state = IDLE; status = "Not connected."; }
  BleWire current = wire;
  if (current != null) current.close();
  if (wake != null && wake.isHeld()) wake.release();
  main.post(() -> { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); });
 }

 static String message(Exception e) {
  if (e instanceof SecurityException) return "Missing Bluetooth permission.";
  String m = e.getMessage();
  return m == null ? e.getClass().getSimpleName() : m;
 }

 private void loadLast() {
  SharedPreferences p = getSharedPreferences("g3", MODE_PRIVATE);
  lastAddress = p.getString("device", "");
  lastName = p.getString("name", "");
 }

 @Override public void onDestroy() {
  closing = true;
  connected = false;
  manualActive = false;
  manualStatus = "Manual send inactive.";
  if (wire != null) wire.close();
  worker.shutdownNow();
  if (wake != null && wake.isHeld()) wake.release();
  main.removeCallbacksAndMessages(null);
  instance = null;
  if (state != ERROR) state = IDLE;
  log("Service stopped.");
  super.onDestroy();
 }

 @Override public IBinder onBind(Intent intent) { return null; }
}
