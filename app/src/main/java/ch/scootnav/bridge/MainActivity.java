package ch.scootnav.bridge;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.HashSet;

public final class MainActivity extends Activity {
 private static final String[] LANG_CODES = {"system", "fr", "en", "de", "es", "it"};
 private static final String[] LANG_NAMES = {"System", "Français", "English", "Deutsch", "Español", "Italiano"};

 private int BG, SURFACE, SURFACE2, BORDER, BORDER_STRONG, TEXT, MUTED, ACCENT, ACCENT_SOFT, ON_ACCENT,
  DANGER, DANGER_SOFT, SUCCESS, SUCCESS_SOFT, WARN, WARN_SOFT;

 private final Handler handler = new Handler(Looper.getMainLooper());
 private final Runnable refresh = new Runnable() {
  public void run() { render(); handler.postDelayed(this, 1000); }
 };

 private TextView pill, settingsButton, heroEyebrow, heroDistance, heroRoad, heroMeta, heroProvider;
 private TurnIcon heroArrow;
 private Btn gpsButton, liveButton;

 private BluetoothLeScanner scanner;
 private boolean scanning, showAll, searched;
 private final Set<String> seen = new HashSet<>();
 private LinearLayout devicesContainer;
 private TextView scanStatus;
 private AlertDialog scanDialog;

 private boolean wasConnected;

 private final ScanCallback scanCallback = new ScanCallback() {
  @Override public void onScanResult(int type, ScanResult result) { runOnUiThread(() -> found(result)); }
  @Override public void onScanFailed(int code) { runOnUiThread(() -> { scanning = false; notice("Bluetooth scan failed: " + code); render(); }); }
 };
 private static final android.os.ParcelUuid NORDIC = android.os.ParcelUuid.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e");
 private static final android.os.ParcelUuid NINEBOT = android.os.ParcelUuid.fromString("6e400001-0000-0000-006e-696e65626f74");

 // ── Lifecycle ───────────────────────────────────────────────────────────

 @Override public void onCreate(Bundle saved) {
  applySavedLocale();
  setTheme(android.R.style.Theme_Material_NoActionBar);
  super.onCreate(saved);
  palette();
  systemBars();
  buildUi();
  handler.postDelayed(this::maybeOnboarding, 350);
  handler.postDelayed(this::autoConnect, 650);
 }

 @Override public void onResume() {
  super.onResume();
  handler.removeCallbacks(refresh);
  handler.post(refresh);
 }

 @Override public void onPause() {
  stopScan();
  handler.removeCallbacks(refresh);
  super.onPause();
 }

 @Override public void onDestroy() {
  stopScan();
  handler.removeCallbacksAndMessages(null);
  super.onDestroy();
 }

 // ── Language ────────────────────────────────────────────────────────────

 private void applySavedLocale() {
  String code = getSharedPreferences("g3", MODE_PRIVATE).getString("lang", "system");
  if (code == null || code.equals("system")) return;
  Locale locale = Locale.forLanguageTag(code);
  Locale.setDefault(locale);
  Configuration config = new Configuration(getResources().getConfiguration());
  config.setLocale(locale);
  getResources().updateConfiguration(config, getResources().getDisplayMetrics());
 }

 private void setLanguage(String code) {
  getSharedPreferences("g3", MODE_PRIVATE).edit().putString("lang", code).apply();
  recreate();
 }

 // ── Main screen ─────────────────────────────────────────────────────────

 private void buildUi() {
  LinearLayout root = vertical();
  int pad = dp(18);
  root.setOnApplyWindowInsetsListener((view, insets) -> {
   view.setPadding(pad + insets.getSystemWindowInsetLeft(), dp(10) + insets.getSystemWindowInsetTop(),
    pad + insets.getSystemWindowInsetRight(), dp(16) + insets.getSystemWindowInsetBottom());
   return insets.consumeSystemWindowInsets();
  });
  setContentView(root);

  LinearLayout top = new LinearLayout(this);
  top.setGravity(Gravity.CENTER_VERTICAL);
  root.addView(top);

  pill = text("", 12.5f, MUTED, medium());
  pill.setGravity(Gravity.CENTER);
  pill.setPadding(dp(14), dp(9), dp(14), dp(9));
  pill.setBackground(shape(SURFACE2, 99, BORDER));
  pill.setClickable(true);
  pill.setFocusable(true);
  pill.setOnClickListener(v -> showSettings());
  top.addView(pill, new LinearLayout.LayoutParams(0, -2, 1));

  settingsButton = button(getString(R.string.settings), TONAL, this::showSettings);
  settingsButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
  settingsButton.setMinHeight(dp(40));
  LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-2, dp(40));
  slp.leftMargin = dp(10);
  top.addView(settingsButton, slp);

  LinearLayout hero = vertical();
  hero.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.CENTER_VERTICAL);
  hero.setPadding(dp(22), dp(20), dp(22), dp(20));
  hero.setBackground(shape(SURFACE, 20, BORDER));
  LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(-1, 0, 1);
  heroLp.topMargin = dp(16);
  root.addView(hero, heroLp);

  heroEyebrow = text("", 11f, ACCENT, medium());
  heroEyebrow.setLetterSpacing(0.18f);
  heroEyebrow.setGravity(Gravity.CENTER);
  hero.addView(heroEyebrow);

  heroArrow = new TurnIcon(this);
  LinearLayout.LayoutParams arrowLp = new LinearLayout.LayoutParams(dp(124), dp(124));
  arrowLp.topMargin = dp(10);
  hero.addView(heroArrow, arrowLp);

  heroDistance = text("", 48, TEXT, Typeface.DEFAULT_BOLD);
  heroDistance.setGravity(Gravity.CENTER);
  heroDistance.setIncludeFontPadding(false);
  heroDistance.setMaxLines(1);
  heroDistance.setAutoSizeTextTypeUniformWithConfiguration(28, 48, 1, TypedValue.COMPLEX_UNIT_SP);
  hero.addView(heroDistance);

  heroRoad = text("", 16, TEXT, medium());
  heroRoad.setGravity(Gravity.CENTER);
  heroRoad.setMaxLines(2);
  heroRoad.setEllipsize(android.text.TextUtils.TruncateAt.END);
  heroRoad.setAutoSizeTextTypeUniformWithConfiguration(13, 16, 1, TypedValue.COMPLEX_UNIT_SP);
  LinearLayout.LayoutParams roadLp = new LinearLayout.LayoutParams(-1, -2);
  roadLp.topMargin = dp(8);
  hero.addView(heroRoad, roadLp);

  heroMeta = text("", 12, MUTED, null);
  heroMeta.setGravity(Gravity.CENTER);
  heroMeta.setMaxLines(2);
  heroMeta.setEllipsize(android.text.TextUtils.TruncateAt.END);
  LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(-1, -2);
  metaLp.topMargin = dp(8);
  hero.addView(heroMeta, metaLp);

  heroProvider = text("", 10.5f, MUTED, medium());
  heroProvider.setLetterSpacing(0.12f);
  heroProvider.setGravity(Gravity.CENTER);
  LinearLayout.LayoutParams provLp = new LinearLayout.LayoutParams(-1, -2);
  provLp.topMargin = dp(18);
  hero.addView(heroProvider, provLp);

  gpsButton = new Btn(PRIMARY);
  gpsButton.root.setOnClickListener(v -> onGpsClick());
  LinearLayout.LayoutParams gpsLp = new LinearLayout.LayoutParams(-1, dp(72));
  gpsLp.topMargin = dp(14);
  root.addView(gpsButton.root, gpsLp);

  liveButton = new Btn(TONAL);
  liveButton.root.setOnClickListener(v -> showLive());
  LinearLayout.LayoutParams liveLp = new LinearLayout.LayoutParams(-1, dp(64));
  liveLp.topMargin = dp(10);
  root.addView(liveButton.root, liveLp);

  TextView footer = text(getString(R.string.about_disclaimer), 10.5f, MUTED, null);
  footer.setGravity(Gravity.CENTER);
  footer.setMaxLines(2);
  LinearLayout.LayoutParams footLp = new LinearLayout.LayoutParams(-1, -2);
  footLp.topMargin = dp(12);
  root.addView(footer, footLp);
 }

 private void onGpsClick() {
  if (ConnectService.connected) {
   ConnectService.arm(!ConnectService.armed);
   render();
   return;
  }
  if (ConnectService.state == ConnectService.CONNECTING || ConnectService.state == ConnectService.PAIRING) {
   notice(getString(R.string.status_connecting));
   return;
  }
  if (hasLast()) connect(lastAddress(), lastName(), false);
  else showScan();
 }

 private void render() {
  if (isFinishing()) return;
  boolean connected = ConnectService.connected;
  int state = ConnectService.state;
  boolean retrying = !connected && state == ConnectService.ERROR && ConnectService.instance != null;
  NinebotClient.Telemetry telemetry = ConnectService.telemetry;
  int battery = telemetry == null ? -1 : telemetry.batteryPercent();
  String model = modelName();

  // Status pill: no pulsing dot, just the fact.
  if (connected) {
   pill.setText(battery >= 0 ? getString(R.string.status_connected, model, battery)
    : getString(R.string.status_connected_unknown, model));
   pill.setTextColor(ACCENT);
   pill.setBackground(shape(ACCENT_SOFT, 99, 0));
  } else if (state == ConnectService.PAIRING) {
   pill.setText(R.string.status_pairing_press);
   pill.setTextColor(WARN);
   pill.setBackground(shape(WARN_SOFT, 99, 0));
  } else if (state == ConnectService.CONNECTING || retrying) {
   pill.setText(R.string.status_connecting);
   pill.setTextColor(WARN);
   pill.setBackground(shape(WARN_SOFT, 99, 0));
  } else if (state == ConnectService.ERROR) {
   pill.setText(R.string.status_error);
   pill.setTextColor(DANGER);
   pill.setBackground(shape(DANGER_SOFT, 99, 0));
  } else {
   pill.setText(R.string.status_offline);
   pill.setTextColor(MUTED);
   pill.setBackground(shape(SURFACE2, 99, BORDER));
  }

  // Big glove-friendly GPS button.
  if (!connected) {
   if (state == ConnectService.PAIRING) {
    gpsButton.set(getString(R.string.status_pairing), getString(R.string.status_pairing_press));
    gpsButton.style(TONAL);
   } else {
    String title = state == ConnectService.CONNECTING || retrying ? getString(R.string.status_connecting)
     : hasLast() ? getString(R.string.action_reconnect) : getString(R.string.action_connect);
    gpsButton.set(title, getString(R.string.action_connect_sub));
    gpsButton.style(state == ConnectService.CONNECTING || retrying ? TONAL : PRIMARY);
   }
  } else if (ConnectService.armed) {
   gpsButton.set(getString(R.string.action_pause),
    ConnectService.state == ConnectService.NAVIGATING ? getString(R.string.gps_live_sub) : getString(R.string.gps_waiting_sub));
   gpsButton.style(OUTLINE_DANGER);
  } else {
   gpsButton.set(getString(R.string.action_start), getString(R.string.gps_paused_sub));
   gpsButton.style(PRIMARY);
  }

  // Speed is the headline; range is labelled so the two numbers can't be confused.
  boolean fresh = telemetry != null && System.currentTimeMillis() - telemetry.ts < 8000;
  String speedText = !fresh || telemetry.speedKmh() < 0 ? "—"
   : Math.max(0, Math.round(telemetry.speedKmh())) + " " + getString(R.string.unit_kmh);
  String rangeText = !fresh || telemetry.rangeKm() < 0 ? "—" : formatKm(telemetry.rangeKm());
  liveButton.set(speedText, getString(R.string.range_sub, rangeText));
  liveButton.style(TONAL);

  // Hero preview of exactly what the TFT receives.
  MapsState.Sample sample = MapsState.current;
  boolean listener = MapsState.listenerReady;
  boolean manual = ConnectService.manualActive;
  boolean live = connected && listener && ConnectService.armed && sample != null && !manual;
  int arrowColor = live ? ACCENT : MUTED;

  heroEyebrow.setText(R.string.hero_eyebrow);
  heroEyebrow.setTextColor(live ? ACCENT : MUTED);

  if (manual) {
   heroArrow.set(-1, ACCENT);
   heroDistance.setText("");
   heroRoad.setText(R.string.hero_manual);
   heroMeta.setText(R.string.advanced_mode);
   heroProvider.setText(R.string.google_maps_ready);
   heroProvider.setTextColor(MUTED);
  } else if (!connected) {
   heroArrow.set(-1, MUTED);
   heroDistance.setText("");
   heroRoad.setText(R.string.hero_connect);
   heroMeta.setText(R.string.hero_connect_sub);
   heroProvider.setText(state == ConnectService.ERROR && !retrying ? getString(R.string.status_error) : "");
   heroProvider.setTextColor(DANGER);
  } else if (!listener) {
   heroArrow.set(-1, WARN);
   heroDistance.setText("");
   heroRoad.setText(R.string.notifications_off);
   heroMeta.setText(R.string.notifications_off_sub);
   heroProvider.setText(R.string.google_maps_off);
   heroProvider.setTextColor(WARN);
  } else if (!ConnectService.armed) {
   heroArrow.set(-1, MUTED);
   heroDistance.setText("");
   heroRoad.setText(R.string.hero_paused);
   heroMeta.setText(R.string.hero_paused_sub);
   heroProvider.setText(R.string.google_maps_ready);
   heroProvider.setTextColor(MUTED);
  } else if (sample == null) {
   heroArrow.set(-1, MUTED);
   heroDistance.setText("");
   heroRoad.setText(R.string.hero_waiting);
   heroMeta.setText(R.string.hero_waiting_sub);
   heroProvider.setText(R.string.google_maps_ready);
   heroProvider.setTextColor(MUTED);
  } else {
   heroArrow.set(sample.icon, arrowColor);
   heroDistance.setText(sample.step <= 0 ? getString(R.string.hero_now) : formatDistance(sample.step));
   heroRoad.setText(sample.road == null || sample.road.isEmpty() ? getString(R.string.hero_follow) : sample.road);
   int minutes = Math.max(1, (sample.seconds + 59) / 60);
   heroMeta.setText(sample.distancePlaceholder
    ? getString(R.string.hero_minutes, minutes)
    : getString(R.string.hero_remaining, formatKm(sample.remaining / 1000.0), minutes));
   heroProvider.setText(R.string.google_maps_live);
   heroProvider.setTextColor(ACCENT);
  }

  heroDistance.setTextColor(TEXT);
  heroRoad.setTextColor(TEXT);
  heroMeta.setTextColor(MUTED);

  if (connected != wasConnected) {
   wasConnected = connected;
   if (connected) ConnectService.log("UI: scooter connected.");
  }
 }

 private void autoConnect() {
  if (!hasLast() || !allowed() || ConnectService.connected) return;
  if (ConnectService.instance == null) {
   connect(lastAddress(), lastName(), false);
   return;
  }
  // The service is alive but reconnecting: let it know the app is open again.
  ConnectService.autoReconnect = true;
  connect(lastAddress(), lastName(), false);
 }

 // ── Live telemetry sheet ────────────────────────────────────────────────

 private void showLive() {
  LinearLayout body = vertical();
  body.setPadding(dp(20), dp(10), dp(20), dp(4));

  LinearLayout top = new LinearLayout(this);
  top.setGravity(Gravity.CENTER_VERTICAL);
  body.addView(top);
  TextView speed = bigMetric(top, getString(R.string.telem_speed), "—", getString(R.string.unit_kmh));
  TextView battery = bigMetric(top, getString(R.string.telem_battery), "—", "%");
  TextView range = bigMetric(top, getString(R.string.telem_range), "—", getString(R.string.unit_km));

  addTo(body, divider(), 12);

  TextView temp = detailRow(body, getString(R.string.telem_temp));
  TextView trip = detailRow(body, getString(R.string.telem_total));
  TextView model = detailRow(body, getString(R.string.live_model));
  TextView updated = detailRow(body, getString(R.string.live_updated));

  TextView note = text(getString(R.string.live_note), 12, MUTED, null);
  LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-1, -2);
  nlp.topMargin = dp(16);
  body.addView(note, nlp);

  AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.live_title)
   .setView(body).setNegativeButton(R.string.close, null).create();
  Runnable update = () -> {
   NinebotClient.Telemetry t = ConnectService.telemetry;
   speed.setText(t == null || t.speedKmh() < 0 ? "—" : String.valueOf(Math.round(t.speedKmh())));
   battery.setText(t == null || t.batteryPercent() < 0 ? "—" : String.valueOf(t.batteryPercent()));
   range.setText(t == null || t.rangeKm() < 0 ? "—" : formatKm(t.rangeKm()));
   temp.setText(t == null || t.temp < -40 || t.temp > 1500 ? "—" : formatTemp(t.temp));
   trip.setText(t == null || t.tripKm() < 0 ? "—" : formatKm(t.tripKm()));
   model.setText(modelName());
   updated.setText(t == null || t.ts <= 0 ? "—" : new java.text.SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new java.util.Date(t.ts)));
  };
  final Runnable[] tick = new Runnable[1];
  tick[0] = () -> { if (dialog.isShowing()) { update.run(); handler.postDelayed(tick[0], 1000); } };
  dialog.setOnShowListener(d -> { update.run(); handler.postDelayed(tick[0], 1000); });
  dialog.setOnDismissListener(d -> handler.removeCallbacks(tick[0]));
  dialog.show();
 }

 private TextView bigMetric(LinearLayout row, String label, String value, String unit) {
  LinearLayout cell = vertical();
  cell.setGravity(Gravity.CENTER);
  cell.setPadding(dp(6), dp(6), dp(6), dp(6));
  LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
  row.addView(cell, lp);
  TextView v = text(value, 30, TEXT, Typeface.DEFAULT_BOLD);
  v.setGravity(Gravity.CENTER);
  cell.addView(v);
  TextView u = text(unit, 10.5f, MUTED, medium());
  u.setGravity(Gravity.CENTER);
  cell.addView(u);
  TextView l = text(label, 11, MUTED, null);
  l.setGravity(Gravity.CENTER);
  cell.addView(l);
  return v;
 }

 private TextView detailRow(LinearLayout body, String label) {
  LinearLayout row = new LinearLayout(this);
  row.setGravity(Gravity.CENTER_VERTICAL);
  row.setPadding(0, dp(8), 0, dp(8));
  body.addView(row);
  TextView l = text(label, 13.5f, MUTED, null);
  row.addView(l, new LinearLayout.LayoutParams(0, -2, 1));
  TextView v = text("—", 14, TEXT, medium());
  v.setGravity(Gravity.END);
  row.addView(v);
  return v;
 }

 // ── Settings ────────────────────────────────────────────────────────────

 private void showSettings() {
  LinearLayout body = vertical();
  body.setPadding(dp(20), dp(8), dp(20), dp(4));

  section(body, getString(R.string.lang_title));
  LinearLayout languages = new LinearLayout(this);
  languages.setOrientation(LinearLayout.VERTICAL);
  body.addView(languages);
  String current = getSharedPreferences("g3", MODE_PRIVATE).getString("lang", "system");
  for (int i = 0; i < LANG_CODES.length; i++) {
   final String code = LANG_CODES[i];
   String label = code.equals("system") ? getString(R.string.lang_system) : LANG_NAMES[i];
   TextView row = text(label, 14, code.equals(current) ? ACCENT : TEXT, medium());
   row.setPadding(dp(12), dp(10), dp(12), dp(10));
   row.setBackground(shape(code.equals(current) ? ACCENT_SOFT : SURFACE2, 10, code.equals(current) ? 0 : BORDER));
   row.setClickable(true);
   row.setOnClickListener(v -> setLanguage(code));
   LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
   lp.topMargin = dp(6);
   languages.addView(row, lp);
  }

  section(body, getString(R.string.setup_title));
  LinearLayout permissions = vertical();
  body.addView(permissions);
  permissionRow(permissions, getString(R.string.setup_bluetooth), getString(R.string.setup_bluetooth_sub),
   allowed(), getString(R.string.allow), this::permissions);
  permissionRow(permissions, getString(R.string.setup_notifications), getString(R.string.setup_notifications_sub),
   MapsState.listenerReady, getString(R.string.open), this::confirmNotificationAccess);
  permissionRow(permissions, getString(R.string.setup_battery), getString(R.string.setup_battery_sub),
   batteryUnrestricted(), getString(R.string.open), () -> {
    try { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
    catch (Exception e) { notice("Setting unavailable."); }
   });

  section(body, getString(R.string.settings_vehicle));
  LinearLayout scooter = vertical();
  body.addView(scooter);
  addTo(scooter, text(modelName() + (hasLast() ? "" : " · " + getString(R.string.status_offline)), 14, TEXT, medium()), 0);
  LinearLayout scooterButtons = new LinearLayout(this);
  scooterButtons.setPadding(0, dp(10), 0, 0);
  scooter.addView(scooterButtons);
  addCell(scooterButtons, button(getString(R.string.settings_change), TONAL, () -> {
   ConnectService service = ConnectService.instance;
   if (service != null && ConnectService.connected) service.disconnect();
   handler.postDelayed(this::showScan, 700);
  }));
  addCell(scooterButtons, button(getString(R.string.settings_disconnect), OUTLINE_DANGER, () -> {
   ConnectService service = ConnectService.instance;
   if (service != null) service.disconnect();
  }));

  section(body, getString(R.string.key_title));
  addTo(body, text(getString(R.string.key_info), 12, MUTED, null), 0);
  TextView key = text(keyPresent() ? maskedKey() : getString(R.string.pair_key_none), 13.5f,
   keyPresent() ? TEXT : MUTED, Typeface.MONOSPACE);
  key.setPadding(dp(12), dp(10), dp(12), dp(10));
  key.setBackground(shape(SURFACE2, 10, BORDER));
  addTo(body, key, 10);
  LinearLayout keyButtons = new LinearLayout(this);
  keyButtons.setPadding(0, dp(10), 0, 0);
  body.addView(keyButtons);
  addCell(keyButtons, button(getString(R.string.pair_key_copy), TONAL, this::exportKey));
  addCell(keyButtons, button(getString(R.string.pair_key_import), TONAL, this::importKey));
  addTo(body, text(getString(R.string.key_back_segway), 12, MUTED, null), 10);

  section(body, getString(R.string.adv_title));
  LinearLayout advancedBody = vertical();
  body.addView(advancedBody);
  advancedBody.setVisibility(View.GONE);
  final TextView[] advRef = new TextView[1];
  TextView advToggle = button(getString(R.string.adv_show), TONAL, () -> {
   boolean open = advancedBody.getVisibility() != View.VISIBLE;
   advancedBody.setVisibility(open ? View.VISIBLE : View.GONE);
   advRef[0].setText(open ? R.string.adv_hide : R.string.adv_show);
  });
  advRef[0] = advToggle;
  addTo(body, advToggle, 0);
  LinearLayout advRows = new LinearLayout(this);
  advRows.setOrientation(LinearLayout.VERTICAL);
  advancedBody.addView(advRows);
  addTo(advRows, button(getString(R.string.adv_log), TONAL, () -> {
   clip("Steer log", ConnectService.logs());
   toast(getString(R.string.adv_log_copied));
  }), 8);
  addTo(advRows, button(getString(R.string.adv_diag), TONAL, () -> {
   clip("Steer Maps diagnostic", MapsState.diagnostic);
   toast(getString(R.string.adv_diag_copied));
  }), 8);
  addTo(advRows, button(getString(R.string.adv_dump), TONAL, () -> {
   clip("Steer raw Maps notification", MapsState.diagnostic);
   toast(getString(R.string.adv_dump_copied));
  }), 8);
  addTo(advRows, button(getString(R.string.adv_test), TONAL, () -> {
   ConnectService service = ConnectService.instance;
   if (service == null || !ConnectService.connected) notice(getString(R.string.connect_first));
   else { service.displayTest(); toast(getString(R.string.send_test)); }
  }), 8);
  addTo(advRows, button(getString(R.string.adv_manual), TONAL, this::manualDialog), 8);

  section(body, getString(R.string.about_title));
  addTo(body, text(getString(R.string.about_version), 13, TEXT, medium()), 0);
  addTo(body, text(getString(R.string.about_disclaimer), 12.5f, TEXT, null), 6);
  addTo(body, text(getString(R.string.about_body), 12, MUTED, null), 8);
  addTo(body, text(getString(R.string.about_legal), 11.5f, MUTED, null), 8);

  LinearLayout aboutBtns = new LinearLayout(this);
  aboutBtns.setPadding(0, dp(10), 0, 0);
  body.addView(aboutBtns);
  addCell(aboutBtns, button(getString(R.string.action_guide), TONAL, () -> showGuide(false)));
  addCell(aboutBtns, button(getString(R.string.action_open_maps), TONAL, this::openMaps));
  LinearLayout aboutBtns1b = new LinearLayout(this);
  aboutBtns1b.setPadding(0, dp(8), 0, 0);
  body.addView(aboutBtns1b);
  addCell(aboutBtns1b, button(getString(R.string.action_privacy), TONAL, this::showPrivacy));
  LinearLayout aboutBtns2 = new LinearLayout(this);
  aboutBtns2.setPadding(0, dp(8), 0, 0);
  body.addView(aboutBtns2);
  addCell(aboutBtns2, button(getString(R.string.action_reset), OUTLINE_DANGER, this::confirmReset));

  AlertDialog dialog = new AlertDialog.Builder(this)
   .setTitle(R.string.settings)
   .setView(wrapScroll(body))
   .setNegativeButton(R.string.close, null)
   .create();
  dialog.show();
 }

 private void section(LinearLayout parent, String label) {
  TextView title = text(label.toUpperCase(Locale.getDefault()), 10.5f, ACCENT, medium());
  title.setLetterSpacing(0.14f);
  LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
  lp.topMargin = dp(22);
  lp.bottomMargin = dp(8);
  parent.addView(title, lp);
 }

 private void permissionRow(LinearLayout parent, String title, String sub, boolean granted, String action, Runnable run) {
  LinearLayout row = new LinearLayout(this);
  row.setGravity(Gravity.CENTER_VERTICAL);
  row.setPadding(0, dp(8), 0, dp(8));
  parent.addView(row);
  LinearLayout texts = vertical();
  row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
  texts.addView(text(title, 14, TEXT, medium()));
  texts.addView(text(sub, 11.5f, MUTED, null));
  TextView state = text(granted ? getString(R.string.setup_granted) : action, 12,
   granted ? SUCCESS : ACCENT, medium());
  state.setPadding(dp(10), dp(7), dp(10), dp(7));
  state.setBackground(shape(granted ? SUCCESS_SOFT : ACCENT_SOFT, 9, 0));
  if (!granted) {
   state.setClickable(true);
   state.setOnClickListener(v -> run.run());
  }
  row.addView(state);
 }

 private void showScan() {
  if (!allowed()) { permissions(); return; }
  if (ConnectService.connected) { notice(getString(R.string.status_connected_unknown, modelName())); return; }
  LinearLayout body = vertical();
  body.setPadding(dp(20), dp(8), dp(20), dp(4));
  scanStatus = text(getString(R.string.scan_scanning), 13, MUTED, null);
  body.addView(scanStatus);
  devicesContainer = vertical();
  LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, -2);
  dlp.topMargin = dp(8);
  body.addView(devicesContainer, dlp);
  LinearLayout actions = new LinearLayout(this);
  actions.setPadding(0, dp(10), 0, 0);
  body.addView(actions);
  addCell(actions, button(getString(R.string.scan_again), TONAL, this::startScan));
  addCell(actions, button(getString(R.string.scan_show_all), TONAL, () -> { showAll = true; startScan(); }));
  addTo(body, text(getString(R.string.scan_hint), 12, MUTED, null), 10);

  scanDialog = new AlertDialog.Builder(this).setTitle(R.string.scan_title).setView(wrapScroll(body))
   .setNegativeButton(R.string.cancel, null).create();
  scanDialog.setOnShowListener(d -> startScan());
  scanDialog.setOnDismissListener(d -> { stopScan(); scanDialog = null; });
  scanDialog.show();
 }

 private void startScan() {
  if (!allowed()) { permissions(); return; }
  stopScan();
  BluetoothAdapter adapter = ((BluetoothManager) getSystemService(BLUETOOTH_SERVICE)).getAdapter();
  if (adapter == null || !adapter.isEnabled()) { notice("Turn Bluetooth on."); return; }
  scanner = adapter.getBluetoothLeScanner();
  if (scanner == null) { notice("Bluetooth scanner unavailable."); return; }
  if (devicesContainer != null) devicesContainer.removeAllViews();
  seen.clear();
  scanning = true;
  searched = true;
  if (scanStatus != null) scanStatus.setText(R.string.scan_scanning);
  try {
   scanner.startScan(null, new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scanCallback);
  } catch (Exception e) { scanning = false; notice(ConnectService.message(e)); return; }
  handler.postDelayed(() -> {
   boolean empty = seen.isEmpty();
   stopScan();
   if (scanStatus != null) scanStatus.setText(empty ? R.string.scan_none : R.string.scan_again);
  }, 10000);
 }

 private void stopScan() {
  if (scanner != null && scanning) {
   try { scanner.stopScan(scanCallback); } catch (Exception ignored) {}
  }
  scanning = false;
 }

 private void found(ScanResult result) {
  if (!scanning || result.getScanRecord() == null) return;
  String name = result.getScanRecord().getDeviceName();
  if (name == null) name = result.getDevice().getName();
  if (name == null || name.trim().isEmpty()) return;
  List<android.os.ParcelUuid> services = result.getScanRecord().getServiceUuids();
  boolean ninebot = services != null && (services.contains(NORDIC) || services.contains(NINEBOT));
  if (!isG3(name) && !ninebot && !showAll) return;
  String address = result.getDevice().getAddress();
  if (!seen.add(address)) return;
  final String finalName = name;
  deviceRow(name, ninebot, result.getRssi(), () -> {
   if (scanDialog != null) scanDialog.dismiss();
   connect(address, finalName, false);
  });
 }

 private void deviceRow(String name, boolean ninebot, int rssi, Runnable action) {
  LinearLayout item = new LinearLayout(this);
  item.setGravity(Gravity.CENTER_VERTICAL);
  item.setPadding(dp(14), dp(12), dp(14), dp(12));
  item.setBackground(pressable(SURFACE2, 12, BORDER, TEXT));
  item.setClickable(true);
  item.setOnClickListener(v -> action.run());
  TextView icon = text(isG3(name) ? "G3" : ninebot ? "NB" : "?", 12, ACCENT, Typeface.DEFAULT_BOLD);
  icon.setGravity(Gravity.CENTER);
  icon.setBackground(shape(ACCENT_SOFT, 8, 0));
  item.addView(icon, new LinearLayout.LayoutParams(dp(36), dp(36)));
  LinearLayout texts = vertical();
  LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
  lp.leftMargin = dp(12);
  item.addView(texts, lp);
  texts.addView(text(isG3(name) ? "Ninebot MAX G3" : name, 14.5f, TEXT, medium()));
  texts.addView(text((rssi >= -65 ? "Strong" : rssi >= -80 ? "Medium" : "Weak") + " · " + rssi + " dBm", 11.5f, MUTED, null));
  item.addView(text(getString(R.string.connect_action), 13, ACCENT, medium()));
  if (devicesContainer != null) addTo(devicesContainer, item, 8);
 }

 // ── Advanced: manual arrow ──────────────────────────────────────────────

 private void manualDialog() {
  LinearLayout form = vertical();
  form.setPadding(dp(20), dp(8), dp(20), 0);
  SharedPreferences p = getSharedPreferences("g3", MODE_PRIVATE);

  fieldLabel(form, getString(R.string.manual_direction));
  Spinner direction = new Spinner(this);
  String[] names = {"Straight", "Left", "Right", "Slight left", "Slight right", "Sharp left", "Sharp right", "U-turn", "Roundabout right", "Roundabout left", "Arrival"};
  int[] icons = {9, 2, 3, 4, 5, 6, 7, 8, 11, 12, 15};
  ArrayAdapter<String> options = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, names);
  options.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
  direction.setAdapter(options);
  direction.setSelection(Math.min(names.length - 1, Math.max(0, p.getInt("manualDirection", 1))));
  form.addView(direction);

  EditText road = manualField(form, getString(R.string.manual_street), p.getString("manualRoad", "TEST STREET"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
  EditText step = manualField(form, getString(R.string.manual_step), p.getString("manualStep", "100"), InputType.TYPE_CLASS_NUMBER);
  EditText minutes = manualField(form, getString(R.string.manual_minutes), p.getString("manualMinutes", "5"), InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
  EditText remaining = manualField(form, getString(R.string.manual_remaining), p.getString("manualRemaining", "1337"), InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
  EditText duration = manualField(form, getString(R.string.manual_duration), p.getString("manualDuration", "0"), InputType.TYPE_CLASS_NUMBER);
  CheckBox countdown = new CheckBox(this);
  countdown.setText(R.string.manual_countdown);
  countdown.setButtonTintList(ColorStateList.valueOf(ACCENT));
  countdown.setChecked(p.getBoolean("manualCountdown", false));
  addTo(form, countdown, 10);
  addTo(form, text(getString(R.string.manual_works), 12, MUTED, null), 8);
  TextView error = text("", 13, DANGER, medium());
  addTo(form, error, 6);

  AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.manual_title).setView(wrapScroll(form))
   .setPositiveButton(R.string.manual_continuous, null)
   .setNeutralButton(R.string.manual_once, null)
   .setNegativeButton(R.string.cancel, null).create();
  dialog.setOnShowListener(shown -> {
   for (int which : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEUTRAL, AlertDialog.BUTTON_NEGATIVE})
    dialog.getButton(which).setTextColor(ACCENT);
   for (int which : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEUTRAL}) {
    final boolean repeat = which == AlertDialog.BUTTON_POSITIVE;
    dialog.getButton(which).setOnClickListener(v -> {
     try {
      ConnectService service = ConnectService.instance;
      if (service == null || !ConnectService.connected) throw new IllegalArgumentException(getString(R.string.connect_first));
      ManualSender.Config config = ManualSender.Config.parse(icons[direction.getSelectedItemPosition()],
       road.getText().toString(), step.getText().toString(), remaining.getText().toString(),
       minutes.getText().toString(), duration.getText().toString(), repeat, countdown.isChecked());
      p.edit().putInt("manualDirection", direction.getSelectedItemPosition())
       .putString("manualRoad", road.getText().toString())
       .putString("manualStep", step.getText().toString())
       .putString("manualMinutes", minutes.getText().toString())
       .putString("manualRemaining", remaining.getText().toString())
       .putString("manualDuration", duration.getText().toString())
       .putBoolean("manualCountdown", countdown.isChecked()).apply();
      service.startManual(config);
      dialog.dismiss();
     } catch (Exception e) { error.setText(ConnectService.message(e)); }
    });
   }
  });
  dialog.show();
 }

 private void fieldLabel(LinearLayout parent, String label) {
  addTo(parent, text(label, 12.5f, MUTED, medium()), 12);
 }

 private EditText manualField(LinearLayout parent, String label, String value, int type) {
  fieldLabel(parent, label);
  EditText edit = new EditText(this);
  edit.setInputType(type);
  edit.setSingleLine(true);
  edit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(200)});
  edit.setText(value);
  edit.setContentDescription(label);
  edit.setBackgroundTintList(ColorStateList.valueOf(ACCENT));
  parent.addView(edit);
  return edit;
 }

 // ── Pairing key ─────────────────────────────────────────────────────────

 private boolean keyPresent() { return storedKeyHex() != null; }

 private String maskedKey() {
  String key = storedKeyHex();
  if (key == null) return getString(R.string.pair_key_none);
  return key.substring(0, 4) + " · " + key.substring(key.length() - 4);
 }

 private String storedKeyHex() {
  SharedPreferences p = getSharedPreferences("g3", MODE_PRIVATE);
  String address = p.getString("device", null);
  String key = address == null ? null : p.getString("pair:" + address, null);
  if (key == null) return null;
  try { return NinebotCrypto.hex(Base64.decode(key, Base64.NO_WRAP)); }
  catch (Exception e) { return null; }
 }

 private void exportKey() {
  String key = storedKeyHex();
  if (key == null) { notice(getString(R.string.pair_key_none)); return; }
  ClipData clip = ClipData.newPlainText("Pairing key", key);
  if (Build.VERSION.SDK_INT >= 33) {
   PersistableBundle extras = new PersistableBundle();
   extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
   clip.getDescription().setExtras(extras);
  }
  ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(clip);
  toast(getString(R.string.key_copied));
 }

 private void importKey() {
  String address = lastAddress();
  if (address == null) { notice(getString(R.string.key_import_need_device)); return; }
  ClipboardManager manager = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
  if (!manager.hasPrimaryClip() || manager.getPrimaryClip() == null || manager.getPrimaryClip().getItemCount() == 0) {
   notice(getString(R.string.key_import_none));
   return;
  }
  String raw = manager.getPrimaryClip().getItemAt(0).coerceToText(this).toString().trim();
  byte[] key = parseKey(raw);
  if (key == null) { notice(getString(R.string.key_invalid)); return; }
  getSharedPreferences("g3", MODE_PRIVATE).edit()
   .putString("pair:" + address, Base64.encodeToString(key, Base64.NO_WRAP)).apply();
  toast(getString(R.string.key_imported));
 }

 private static byte[] parseKey(String raw) {
  String hex = raw.replaceAll("[\\s:;-]", "");
  if (hex.matches("(?i)[0-9a-f]{32}")) {
   byte[] out = new byte[16];
   for (int i = 0; i < 16; i++) out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
   return out;
  }
  try {
   byte[] decoded = Base64.decode(raw, Base64.NO_WRAP);
   return decoded.length == 16 ? decoded : null;
  } catch (Exception e) { return null; }
 }

 private void showPrivacy() {
  new AlertDialog.Builder(this)
   .setTitle(R.string.action_privacy)
   .setMessage(R.string.privacy_body)
   .setPositiveButton(R.string.close, null)
   .show();
 }

 private void confirmNotificationAccess() {
  new AlertDialog.Builder(this)
   .setTitle(R.string.notif_disclosure_title)
   .setMessage(R.string.notif_disclosure_body)
   .setPositiveButton(R.string.open, (d, w) -> {
    try { startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); }
    catch (Exception e) { notice(ConnectService.message(e)); }
   })
   .setNegativeButton(R.string.cancel, null)
   .show();
 }

 private void openMaps() {
  Intent i = getPackageManager().getLaunchIntentForPackage(GoogleMapsAdapter.PKG);
  if (i == null) { notice(getString(R.string.no_maps)); return; }
  i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
  startActivity(i);
 }

 private void confirmReset() {
  new AlertDialog.Builder(this)
   .setTitle(R.string.action_reset)
   .setMessage(R.string.reset_confirm)
   .setPositiveButton(R.string.action_reset, (d, w) -> resetApp())
   .setNegativeButton(R.string.cancel, null)
   .show();
 }

 private void resetApp() {
  try {
   getSharedPreferences("g3", MODE_PRIVATE).edit().clear().apply();
   ConnectService service = ConnectService.instance;
   if (service != null) service.disconnect();
   toast(getString(R.string.reset_done));
   recreate();
  } catch (Exception e) {
   notice(ConnectService.message(e));
  }
 }

 // ── First run / intro ───────────────────────────────────────────────────

 private void maybeOnboarding() {
  SharedPreferences p = getSharedPreferences("g3", MODE_PRIVATE);
  if (p.getBoolean("onboarded", false)) return;
  showIntro();
 }

 private void showIntro() {
  SharedPreferences p = getSharedPreferences("g3", MODE_PRIVATE);
  final int[] step = {Math.max(0, Math.min(3, p.getInt("intro_step", 0)))};
  LinearLayout root = vertical();
  root.setPadding(dp(20), dp(8), dp(20), dp(8));
  FrameLayout card = new FrameLayout(this);
  root.addView(card, new LinearLayout.LayoutParams(-1, -2));
  LinearLayout dots = new LinearLayout(this);
  dots.setGravity(Gravity.CENTER);
  LinearLayout.LayoutParams dotsLp = new LinearLayout.LayoutParams(-1, -2);
  dotsLp.topMargin = dp(14);
  root.addView(dots, dotsLp);
  LinearLayout actions = new LinearLayout(this);
  actions.setGravity(Gravity.CENTER_VERTICAL);
  LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(-1, -2);
  actLp.topMargin = dp(14);
  root.addView(actions, actLp);
  TextView back = text(getString(R.string.intro_back), 13, MUTED, medium());
  back.setPadding(dp(8), dp(10), dp(8), dp(10));
  actions.addView(back, new LinearLayout.LayoutParams(0, -2, 1));
  TextView next = text(getString(R.string.intro_next), 14, ON_ACCENT, medium());
  next.setGravity(Gravity.CENTER);
  next.setPadding(dp(22), dp(12), dp(22), dp(12));
  next.setBackground(shape(ACCENT, 12, 0));
  actions.addView(next, new LinearLayout.LayoutParams(-2, -2));

  AlertDialog dialog = new AlertDialog.Builder(this)
   .setView(wrapScroll(root))
   .setCancelable(false)
   .create();

  final Runnable[] refresh = new Runnable[1];
  refresh[0] = () -> {
   card.removeAllViews();
   dots.removeAllViews();
   int total = 4;
   for (int i = 0; i < total; i++) {
    View dot = new View(this);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(i == step[0] ? 18 : 7), dp(7));
    lp.leftMargin = dp(3); lp.rightMargin = dp(3);
    dot.setBackground(shape(i == step[0] ? ACCENT : BORDER, 9, 0));
    dots.addView(dot, lp);
   }
   back.setVisibility(step[0] == 0 ? View.INVISIBLE : View.VISIBLE);
   next.setText(step[0] == 0 ? R.string.intro_next
    : step[0] == 1 ? R.string.intro_next
    : step[0] == 2 ? R.string.intro_accept
    : R.string.intro_start);
   View page;
   if (step[0] == 0) page = introLanguage(p, dialog);
   else if (step[0] == 1) page = introWelcome();
   else if (step[0] == 2) page = introTerms();
   else page = introHow();
   page.setAlpha(0f);
   page.setTranslationX(dp(10));
   card.addView(page);
   page.animate().alpha(1f).translationX(0).setDuration(180).start();
  };

  back.setOnClickListener(v -> { if (step[0] > 0) { step[0]--; refresh[0].run(); } });
  next.setOnClickListener(v -> {
   if (step[0] < 3) { step[0]++; refresh[0].run(); return; }
   p.edit().putBoolean("onboarded", true).remove("intro_step").apply();
   dialog.dismiss();
   render();
  });

  refresh[0].run();
  dialog.show();
 }

 private View introLanguage(SharedPreferences p, AlertDialog dialog) {
  LinearLayout page = vertical();
  page.addView(text(getString(R.string.intro_choose_lang), 26, TEXT, Typeface.DEFAULT_BOLD));
  addTo(page, text(getString(R.string.intro_choose_lang_sub), 13.5f, MUTED, null), 8);
  LinearLayout list = vertical();
  LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
  lp.topMargin = dp(18);
  page.addView(list, lp);
  String[][] langs = {{"system", getString(R.string.lang_system)}, {"fr","Français"}, {"en","English"}, {"de","Deutsch"}, {"es","Español"}, {"it","Italiano"}};
  final String[] current = {p.getString("lang", "system")};
  for (String[] lang : langs) {
   TextView row = text(lang[1], 15, TEXT, medium());
   row.setPadding(dp(16), dp(14), dp(16), dp(14));
   boolean selected = lang[0].equals(current[0]);
   row.setBackground(shape(selected ? ACCENT_SOFT : SURFACE2, 12, selected ? ACCENT : BORDER));
   row.setTextColor(selected ? ACCENT : TEXT);
   LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
   rlp.bottomMargin = dp(8);
   list.addView(row, rlp);
   row.setOnClickListener(v -> {
    p.edit().putString("lang", lang[0]).putInt("intro_step", 1).apply();
    dialog.dismiss();
    recreate();
   });
  }
  return page;
 }

 private View introWelcome() {
  LinearLayout page = vertical();
  page.setGravity(Gravity.CENTER_HORIZONTAL);
  TextView logo = text("S", 34, ON_ACCENT, Typeface.DEFAULT_BOLD);
  logo.setGravity(Gravity.CENTER);
  logo.setBackground(shape(ACCENT, 24, 0));
  page.addView(logo, new LinearLayout.LayoutParams(dp(84), dp(84)));
  addTo(page, text(getString(R.string.intro_welcome_title), 28, TEXT, Typeface.DEFAULT_BOLD), 18);
  TextView body = text(getString(R.string.intro_welcome_body), 15, MUTED, null);
  body.setGravity(Gravity.CENTER);
  addTo(page, body, 10);
  return page;
 }

 private View introTerms() {
  LinearLayout page = vertical();
  page.addView(text(getString(R.string.intro_terms_title), 24, TEXT, Typeface.DEFAULT_BOLD));
  addTo(page, text(getString(R.string.intro_terms_body), 13.5f, MUTED, null), 14);
  return page;
 }

 private View introHow() {
  LinearLayout page = vertical();
  page.addView(text(getString(R.string.intro_how_title), 24, TEXT, Typeface.DEFAULT_BOLD));
  addTo(page, howCard("1", getString(R.string.guide_1_title), getString(R.string.intro_how_1)), 16);
  addTo(page, howCard("2", getString(R.string.guide_2_title), getString(R.string.intro_how_2)), 10);
  addTo(page, howCard("3", getString(R.string.guide_3_title), getString(R.string.intro_how_3)), 10);
  return page;
 }

 private View howCard(String n, String title, String body) {
  LinearLayout row = new LinearLayout(this);
  row.setPadding(dp(14), dp(14), dp(14), dp(14));
  row.setBackground(shape(SURFACE2, 14, BORDER));
  row.setGravity(Gravity.TOP);
  TextView badge = text(n, 13, ON_ACCENT, medium());
  badge.setGravity(Gravity.CENTER);
  badge.setBackground(shape(ACCENT, 10, 0));
  row.addView(badge, new LinearLayout.LayoutParams(dp(28), dp(28)));
  LinearLayout texts = vertical();
  LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
  lp.leftMargin = dp(12);
  row.addView(texts, lp);
  texts.addView(text(title, 14, TEXT, medium()));
  texts.addView(text(body, 12.5f, MUTED, null));
  return row;
 }

 private void showGuide(boolean firstLaunch) {
  // Keep settings "Guide" simple and non-blocking.
  showIntroGuideDialog();
 }

 private void showIntroGuideDialog() {
  LinearLayout body = vertical();
  body.setPadding(dp(20), dp(8), dp(20), dp(4));
  body.addView(text(getString(R.string.intro_how_title), 22, TEXT, Typeface.DEFAULT_BOLD));
  addTo(body, howCard("1", getString(R.string.guide_1_title), getString(R.string.intro_how_1)), 16);
  addTo(body, howCard("2", getString(R.string.guide_2_title), getString(R.string.intro_how_2)), 10);
  addTo(body, howCard("3", getString(R.string.guide_3_title), getString(R.string.intro_how_3)), 10);
  addTo(body, howCard("!", getString(R.string.guide_warn_title), getString(R.string.guide_warn_body)), 10);
  new AlertDialog.Builder(this)
   .setView(wrapScroll(body))
   .setPositiveButton(R.string.close, null)
   .show();
 }

 // ── Connectivity helpers ────────────────────────────────────────────────

 private void connect(String address, String name, boolean force) {
  if (!allowed()) { permissions(); return; }
  stopScan();
  Intent intent = new Intent(this, ConnectService.class).setAction("connect")
   .putExtra("address", address).putExtra("name", name).putExtra("force", force);
  try { startForegroundService(intent); }
  catch (Exception e) { notice(ConnectService.message(e)); }
  handler.postDelayed(this::render, 200);
 }

 private String lastAddress() {
  return getSharedPreferences("g3", MODE_PRIVATE).getString("device", null);
 }

 private String lastName() {
  return getSharedPreferences("g3", MODE_PRIVATE).getString("name", "");
 }

 private boolean hasLast() { return lastAddress() != null && getSharedPreferences("g3", MODE_PRIVATE).getString("name", null) != null; }

 private boolean allowed() {
  return Build.VERSION.SDK_INT >= 31
   ? checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
   && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
   : checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
 }

 private void permissions() {
  List<String> names = new ArrayList<>();
  if (Build.VERSION.SDK_INT >= 31) {
   names.add(Manifest.permission.BLUETOOTH_SCAN);
   names.add(Manifest.permission.BLUETOOTH_CONNECT);
  } else names.add(Manifest.permission.ACCESS_FINE_LOCATION);
  if (Build.VERSION.SDK_INT >= 33) names.add(Manifest.permission.POST_NOTIFICATIONS);
  requestPermissions(names.toArray(new String[0]), 1);
 }

 @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) { render(); }

 private boolean batteryUnrestricted() {
  try { return ((android.os.PowerManager) getSystemService(POWER_SERVICE)).isIgnoringBatteryOptimizations(getPackageName()); }
  catch (Exception e) { return false; }
 }

 private String modelName() {
  String name = ConnectService.deviceName;
  if (name == null || name.isEmpty()) return getString(R.string.scooter_generic);
  if (name.startsWith("1C")) return "MAX G3";
  return name;
 }

 private static boolean isG3(String name) { return name != null && name.startsWith("1C"); }

 // ── Small UI toolkit ────────────────────────────────────────────────────

 private static final int PRIMARY = 0, TONAL = 1, OUTLINE_DANGER = 2;
 private static final int SELECTED = 3;

 private final class Btn {
  final LinearLayout root;
  final TextView title, sub;

  Btn(int style) {
   root = vertical();
   root.setGravity(Gravity.CENTER);
   root.setPadding(dp(20), dp(12), dp(20), dp(12));
   root.setClickable(true);
   root.setFocusable(true);
   title = text("", 17, TEXT, medium());
   title.setGravity(Gravity.CENTER);
   root.addView(title);
   sub = text("", 12, MUTED, null);
   sub.setGravity(Gravity.CENTER);
   LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
   lp.topMargin = dp(2);
   root.addView(sub, lp);
   this.style(style);
  }

  void set(String titleText, String subText) { title.setText(titleText); sub.setText(subText); }

  void style(int style) {
   int fill, fg, subColor, line = 0;
   switch (style) {
    case OUTLINE_DANGER: fill = SURFACE; fg = DANGER; subColor = MUTED; line = DANGER; break;
    case TONAL: fill = SURFACE2; fg = TEXT; subColor = MUTED; line = BORDER; break;
    default: fill = ACCENT; fg = ON_ACCENT; subColor = ON_ACCENT; line = 0; break;
   }
   title.setTextColor(fg);
   sub.setTextColor(subColor);
   sub.setAlpha(style == PRIMARY ? .72f : 1f);
   root.setBackground(pressable(fill, 15, line, fg));
  }
 }

 private void palette() {
  BG = 0xFF08090A; SURFACE = 0xFF121416; SURFACE2 = 0xFF191C1F;
  BORDER = 0xFF262A2E; BORDER_STRONG = 0xFF3A4046;
  TEXT = 0xFFF2F4F5; MUTED = 0xFF98A2A9;
  ACCENT = 0xFFC6F432; ACCENT_SOFT = 0xFF1C2410; ON_ACCENT = 0xFF0A0C05;
  DANGER = 0xFFFF5B4D; DANGER_SOFT = 0xFF2A1210;
  SUCCESS = 0xFF7BE495; SUCCESS_SOFT = 0xFF10251A;
  WARN = 0xFFFFC24D; WARN_SOFT = 0xFF2A2110;
 }

 private void systemBars() {
  Window w = getWindow();
  w.getDecorView().setBackgroundColor(BG);
  w.setStatusBarColor(BG);
  w.setNavigationBarColor(BG);
  w.getDecorView().setSystemUiVisibility(0);
 }

 private ScrollView wrapScroll(View content) {
  ScrollView scroll = new ScrollView(this);
  scroll.addView(content);
  return scroll;
 }

 private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
 private static Typeface medium() { return Typeface.create("sans-serif-medium", Typeface.NORMAL); }

 private GradientDrawable shape(int fill, int radius, int stroke) {
  GradientDrawable g = new GradientDrawable();
  g.setColor(fill);
  g.setCornerRadius(dp(radius));
  if (stroke != 0) g.setStroke(dp(1), stroke);
  return g;
 }

 private Drawable pressable(int fill, int radius, int stroke, int ink) {
  return new RippleDrawable(ColorStateList.valueOf((ink & 0xFFFFFF) | 0x33000000),
   shape(fill, radius, stroke), shape(0xFFFFFFFF, radius, 0));
 }

 private LinearLayout vertical() {
  LinearLayout l = new LinearLayout(this);
  l.setOrientation(LinearLayout.VERTICAL);
  return l;
 }

 private TextView text(String value, float sp, int color, Typeface face) {
  TextView t = new TextView(this);
  t.setText(value);
  t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
  t.setTextColor(color);
  if (face != null) t.setTypeface(face);
  t.setLineSpacing(0, 1.12f);
  return t;
 }

 private void addTo(LinearLayout parent, View v, int top) {
  LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
  lp.topMargin = dp(top);
  parent.addView(v, lp);
 }

 private void addCell(LinearLayout row, View v) {
  LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
  if (row.getChildCount() > 0) lp.leftMargin = dp(8);
  row.addView(v, lp);
 }

 private View divider() {
  View d = new View(this);
  d.setBackgroundColor(BORDER);
  LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(1));
  lp.topMargin = dp(16);
  lp.bottomMargin = dp(4);
  LinearLayout wrapper = vertical();
  wrapper.addView(d, lp);
  return wrapper;
 }

 private TextView button(String label, int style, Runnable action) {
  TextView b = text(label, 13, TEXT, medium());
  b.setGravity(Gravity.CENTER);
  b.setMinHeight(dp(42));
  b.setPadding(dp(14), dp(8), dp(14), dp(8));
  b.setClickable(true);
  b.setFocusable(true);
  b.setOnClickListener(v -> action.run());
  int fill, fg, line = 0;
  switch (style) {
   case PRIMARY: fill = ACCENT; fg = ON_ACCENT; break;
   case OUTLINE_DANGER: fill = SURFACE; fg = DANGER; line = DANGER; break;
   case TONAL: fill = SURFACE2; fg = TEXT; line = BORDER; break;
   default: fill = SURFACE2; fg = TEXT; line = BORDER; break;
  }
  b.setTextColor(fg);
  b.setBackground(pressable(fill, 10, line, fg));
  return b;
 }

 private String formatDistance(int meters) {
  return meters < 1000 ? meters + " m" : String.format(Locale.getDefault(), "%.1f km", meters / 1000.0);
 }

 private String formatKm(double km) {
  return String.format(Locale.getDefault(), km < 10 ? "%.1f km" : "%.0f km", km);
 }

 private String formatTemp(int raw) {
  double c = raw > 100 ? raw / 10.0 : raw;
  return String.format(Locale.getDefault(), "%.0f °C", c);
 }

 private void notice(String text) { Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }
 private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show(); }

 private void clip(String label, String value) {
  ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText(label, value));
 }
}
