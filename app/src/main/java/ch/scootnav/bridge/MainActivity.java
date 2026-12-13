package ch.scootnav.bridge;

import android.Manifest;
import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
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
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.PathInterpolator;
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

 private TextView pill, settingsButton, heroValue, heroUnit, heroSub, heroMargin, heroSection,
  speedValue, batteryValue, tempValue, heroEyebrow, heroDistance, heroRoad, heroMeta, heroProvider, previewState;
 private View statusDot;
 private LinearLayout previewCard;
 private int previewStroke = 0xFF262A2E;
 private ValueAnimator previewAnim;
 private int statusDotColor;
 private ValueAnimator pulseAnim;
 private TurnIcon heroArrow;
 private RangeRing rangeRing;
 private FrameLayout gaugeWrap;
 private int routeBase = -1;
 private boolean heroLive;
 private LinearLayout quickTips;
 private int shownArrow = Integer.MIN_VALUE;
 private Btn gpsButton;
 private final List<View> entrance = new ArrayList<>();
 private final java.util.Map<View, ValueAnimator> tintAnims = new java.util.HashMap<>();

 private BluetoothLeScanner scanner;
 private boolean scanning, showAll, searched;
 private final Set<String> seen = new HashSet<>();
 private LinearLayout devicesContainer;
 private TextView scanStatus;
 private Sheet scanDialog;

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
  setTheme(R.style.Theme_Steer);
  super.onCreate(saved);
  palette();
  systemBars();
  buildUi();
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
  if (pulseAnim != null) { pulseAnim.cancel(); pulseAnim = null; statusDot.setAlpha(1f); }
  super.onPause();
 }

 @Override public void onDestroy() {
  stopScan();
  handler.removeCallbacksAndMessages(null);
  super.onDestroy();
 }

 // ── Language ────────────────────────────────────────────────────────────

 private void applySavedLocale() {
  String code = getSharedPreferences("g3", MODE_PRIVATE).getString("lang", "en");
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
  int pad = dp(22);

  // The primary action stays pinned in the thumb zone while the content
  // scrolls behind a soft fade — no reaching, no hunting on short phones.
  FrameLayout frame = new FrameLayout(this);
  ScrollView page = new ScrollView(this);
  page.setFillViewport(true);
  page.setClipToPadding(false);
  page.setOverScrollMode(View.OVER_SCROLL_NEVER);
  page.setVerticalScrollBarEnabled(false);
  page.addView(root, new FrameLayout.LayoutParams(-1, -2));
  frame.addView(page, new FrameLayout.LayoutParams(-1, -1));

  LinearLayout dock = new LinearLayout(this);
  dock.setOrientation(LinearLayout.VERTICAL);
  GradientDrawable fade = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
   new int[]{0x000B0C0D, BG});
  dock.setBackground(fade);
  frame.addView(dock, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

  frame.setOnApplyWindowInsetsListener((view, insets) -> {
   int left = pad + insets.getSystemWindowInsetLeft();
   int right = pad + insets.getSystemWindowInsetRight();
   int bottom = dp(10) + insets.getSystemWindowInsetBottom();
   root.setPadding(left, dp(12) + insets.getSystemWindowInsetTop(), right,
    dp(16) + insets.getSystemWindowInsetBottom() + dp(86));
   dock.setPadding(left, dp(10), right, bottom);
   return insets.consumeSystemWindowInsets();
  });
  setContentView(frame);

  LinearLayout top = new LinearLayout(this);
  top.setGravity(Gravity.CENTER_VERTICAL);
  root.addView(top);

  TextView brand = text("STEER", 30, TEXT, display());
  brand.setIncludeFontPadding(false);
  brand.setLetterSpacing(0.02f);
  top.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));

  settingsButton = text(upper(getString(R.string.settings)), 10.5f, MUTED, medium());
  settingsButton.setLetterSpacing(0.14f);
  settingsButton.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
  settingsButton.setPadding(dp(12), dp(12), 0, dp(12));
  settingsButton.setMinHeight(dp(48));
  settingsButton.setMaxLines(2);
  settingsButton.setClickable(true);
  settingsButton.setFocusable(true);
  settingsButton.setOnClickListener(v -> { haptic(); showSettings(); });
  top.addView(settingsButton);

  pill = text("", 12.5f, MUTED, medium());
  pill.setLetterSpacing(0.01f);
  pill.setPadding(0, dp(8), dp(2), dp(8));

  LinearLayout statusRow = new LinearLayout(this);
  statusRow.setGravity(Gravity.CENTER_VERTICAL);
  statusRow.setMinimumHeight(dp(46));
  statusRow.setClickable(true);
  statusRow.setFocusable(true);
  statusRow.setOnClickListener(v -> { haptic(); showSettings(); });
  press(statusRow);
  LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(-1, -2);
  pillLp.topMargin = dp(2);
  root.addView(statusRow, pillLp);

  statusDot = new View(this);
  statusDot.setBackground(shape(MUTED, 4, 0));
  LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(7), dp(7));
  dotLp.rightMargin = dp(9);
  statusRow.addView(statusDot, dotLp);
  statusRow.addView(pill, new LinearLayout.LayoutParams(0, -2, 1));
  TextView statusChevron = text("›", 18, MUTED, null);
  statusChevron.setPadding(dp(8), 0, 0, 0);
  statusRow.addView(statusChevron);

  LinearLayout labelRow = new LinearLayout(this);
  labelRow.setGravity(Gravity.CENTER_VERTICAL);
  View rule = new View(this);
  rule.setBackgroundColor(ACCENT);
  labelRow.addView(rule, new LinearLayout.LayoutParams(dp(18), dp(2)));
  heroSection = text(upper(getString(R.string.hero_section_range)), 10, MUTED, medium());
  heroSection.setLetterSpacing(0.2f);
  LinearLayout.LayoutParams slLabelLp = new LinearLayout.LayoutParams(-2, -2);
  slLabelLp.leftMargin = dp(8);
  labelRow.addView(heroSection, slLabelLp);
  LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(-1, -2);
  labelLp.topMargin = dp(14);
  root.addView(labelRow, labelLp);

  // Gauge + speed
  gaugeWrap = new FrameLayout(this);
  LinearLayout.LayoutParams gaugeLp = new LinearLayout.LayoutParams(-1, dp(236));
  gaugeLp.topMargin = dp(2);
  root.addView(gaugeWrap, gaugeLp);

  gaugeWrap.setClickable(true);
  gaugeWrap.setFocusable(true);
  gaugeWrap.setContentDescription(getString(R.string.telem_speed));
  gaugeWrap.setOnClickListener(v -> { haptic(); showLive(); });
  press(gaugeWrap);

  rangeRing = new RangeRing(this);
  rangeRing.colors(ACCENT, BORDER);
  gaugeWrap.addView(rangeRing, new FrameLayout.LayoutParams(-1, -1));

  LinearLayout gaugeCenter = vertical();
  gaugeCenter.setGravity(Gravity.CENTER);
  gaugeWrap.addView(gaugeCenter, new FrameLayout.LayoutParams(-1, -1));

  heroValue = text("·", 56, TEXT, display());
  heroValue.setIncludeFontPadding(false);
  heroValue.setGravity(Gravity.CENTER);
  heroValue.setLetterSpacing(-0.01f);
  heroValue.setMinWidth(dp(150));
  LinearLayout.LayoutParams heroValueLp = new LinearLayout.LayoutParams(-2, -2);
  heroValueLp.topMargin = dp(3);
  gaugeCenter.addView(heroValue, heroValueLp);

  heroUnit = text(upper(getString(R.string.unit_km)), 11, MUTED, medium());
  heroUnit.setLetterSpacing(0.2f);
  heroUnit.setGravity(Gravity.CENTER);
  gaugeCenter.addView(heroUnit);

  heroSub = text("", 11.5f, MUTED, null);
  heroSub.setGravity(Gravity.CENTER);
  heroSub.setMaxLines(3);
  LinearLayout.LayoutParams heroSubLp = new LinearLayout.LayoutParams(-2, -2);
  heroSubLp.topMargin = dp(7);
  heroSubLp.leftMargin = dp(22);
  heroSubLp.rightMargin = dp(22);
  gaugeCenter.addView(heroSub, heroSubLp);

  // Ride stats, flat columns separated by hairlines.
  LinearLayout stats = new LinearLayout(this);
  stats.setGravity(Gravity.CENTER_VERTICAL);
  LinearLayout.LayoutParams statsLp = new LinearLayout.LayoutParams(-1, -2);
  statsLp.topMargin = dp(8);
  root.addView(stats, statsLp);

  speedValue = statCell(stats, getString(R.string.telem_speed), "–");
  statsDivider(stats);
  batteryValue = statCell(stats, getString(R.string.telem_battery), "–");
  statsDivider(stats);
  tempValue = statCell(stats, getString(R.string.telem_temp), "–");

  heroMargin = text("", 9.5f, SUCCESS, medium());
  heroMargin.setLetterSpacing(0.12f);
  heroMargin.setGravity(Gravity.CENTER);
  heroMargin.setVisibility(View.GONE);
  addTo(root, heroMargin, 8);

  // Push the action into the thumb zone: the preview and CTA live at the bottom.
  View middle = new View(this);
  root.addView(middle, new LinearLayout.LayoutParams(-1, 0, 1));

  View divider = new View(this);
  divider.setBackgroundColor(BORDER);
  LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(-1, dp(1));
  divLp.topMargin = dp(16);
  root.addView(divider, divLp);

  // A physical-looking preview of the scooter TFT: same hierarchy as the real screen.
  previewCard = vertical();
  previewCard.setPadding(dp(16), dp(13), dp(16), dp(13));
  previewCard.setMinimumHeight(dp(124));
  previewCard.setBackground(shape(SURFACE, 18, BORDER));
  LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(-1, -2);
  previewLp.topMargin = dp(14);
  root.addView(previewCard, previewLp);
  LinearLayout preview = previewCard;

  LinearLayout previewHead = new LinearLayout(this);
  previewHead.setGravity(Gravity.CENTER_VERTICAL);
  preview.addView(previewHead, new LinearLayout.LayoutParams(-1, -2));

  heroEyebrow = text(upper(getString(R.string.hero_eyebrow)), 9.5f, MUTED, medium());
  heroEyebrow.setLetterSpacing(0.2f);
  previewHead.addView(heroEyebrow, new LinearLayout.LayoutParams(0, -2, 1));

  previewState = text("", 9.5f, MUTED, medium());
  previewState.setLetterSpacing(0.14f);
  previewState.setGravity(Gravity.END);
  previewHead.addView(previewState);

  LinearLayout navRow = new LinearLayout(this);
  navRow.setGravity(Gravity.CENTER_VERTICAL);
  navRow.setClickable(true);
  navRow.setFocusable(true);
  navRow.setOnClickListener(v -> { haptic(); openMaps(); });
  press(navRow);
  LinearLayout.LayoutParams navRowLp = new LinearLayout.LayoutParams(-1, -2);
  navRowLp.topMargin = dp(12);
  preview.addView(navRow, navRowLp);

  heroArrow = new TurnIcon(this);
  navRow.addView(heroArrow, new LinearLayout.LayoutParams(dp(50), dp(50)));

  LinearLayout navText = vertical();
  LinearLayout.LayoutParams navTextLp = new LinearLayout.LayoutParams(0, -2, 1);
  navTextLp.leftMargin = dp(16);
  navRow.addView(navText, navTextLp);

  heroDistance = text("", 25, TEXT, display());
  heroDistance.setIncludeFontPadding(false);
  navText.addView(heroDistance);

  heroRoad = text("", 14.5f, TEXT, medium());
  heroRoad.setMaxLines(3);
  addTo(navText, heroRoad, 3);

  heroMeta = text("", 11.5f, MUTED, null);
  heroMeta.setMaxLines(3);
  addTo(navText, heroMeta, 3);

  heroProvider = text("", 10, MUTED, medium());
  heroProvider.setLetterSpacing(0.06f);
  heroProvider.setMaxLines(1);
  addTo(preview, heroProvider, 9);

  quickTips = vertical();
  LinearLayout.LayoutParams qtLp = new LinearLayout.LayoutParams(-1, -2);
  qtLp.topMargin = dp(12);
  root.addView(quickTips, qtLp);
  TextView tipsTitle = text(upper(getString(R.string.intro_how_title)), 9, MUTED, medium());
  tipsTitle.setLetterSpacing(0.18f);
  quickTips.addView(tipsTitle);
  quickTips.addView(tipRow("1", getString(R.string.intro_how_1)));
  quickTips.addView(tipRow("2", getString(R.string.intro_how_2)));
  quickTips.addView(tipRow("3", getString(R.string.intro_how_3)));

  gpsButton = new Btn(PRIMARY);
  gpsButton.root.setOnClickListener(v -> onGpsClick());
  gpsButton.root.setOnLongClickListener(v -> {
   haptic();
   if (ConnectService.connected) showSettings();
   else showScan();
   return true;
  });
  dock.addView(gpsButton.root, new LinearLayout.LayoutParams(-1, dp(76)));

  TextView footer = text(getString(R.string.about_disclaimer), 10, MUTED, null);
  footer.setAlpha(.7f);
  footer.setMaxLines(3);
  LinearLayout.LayoutParams footLp = new LinearLayout.LayoutParams(-1, -2);
  footLp.topMargin = dp(10);
  root.addView(footer, footLp);

  for (int i = 0; i < root.getChildCount(); i++) {
   View child = root.getChildAt(i);
   if (child != null) entrance.add(child);
  }
  playEntrance();
  if (animationsEnabled()) {
   dock.setAlpha(0f);
   dock.setTranslationY(dp(16));
   dock.animate().alpha(1f).translationY(0f).setStartDelay(220).setDuration(360)
    .setInterpolator(easeOut()).start();
  }
 }

 private View tipRow(String number, String textValue) {
  LinearLayout row = new LinearLayout(this);
  row.setGravity(Gravity.TOP);
  row.setPadding(0, dp(7), 0, 0);
  TextView n = text(number, 12, ACCENT, display());
  n.setIncludeFontPadding(false);
  row.addView(n, new LinearLayout.LayoutParams(dp(20), -2));
  TextView body = text(textValue, 12, MUTED, null);
  body.setMaxLines(3);
  LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
  lp.leftMargin = dp(8);
  row.addView(body, lp);
  return row;
 }

 private TextView statCell(LinearLayout row, String label, String value) {
  LinearLayout cell = vertical();
  cell.setGravity(Gravity.CENTER);
  row.addView(cell, new LinearLayout.LayoutParams(0, -2, 1));
  TextView v = text(value, 20, TEXT, medium());
  v.setGravity(Gravity.CENTER);
  v.setIncludeFontPadding(false);
  v.setMaxLines(1);
  v.setAutoSizeTextTypeUniformWithConfiguration(14, 20, 1, TypedValue.COMPLEX_UNIT_SP);
  cell.addView(v);
  TextView l = text(upper(label), 8.5f, MUTED, medium());
  l.setLetterSpacing(0.12f);
  l.setGravity(Gravity.CENTER);
  l.setMaxLines(2);
  LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
  lp.topMargin = dp(4);
  cell.addView(l, lp);
  return v;
 }

 private void statsDivider(LinearLayout row) {
  View line = new View(this);
  line.setBackgroundColor(BORDER);
  LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(1), dp(28));
  row.addView(line, lp);
 }

 private void onGpsClick() {
  haptic();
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

 /**
  * Centre readout: while riding it is time left + route progress; parked it is
  * remaining range + charge. Values cross-slide instead of snapping.
  */
 private void rideHero(boolean fresh, NinebotClient.Telemetry telemetry, int battery, boolean live, MapsState.Sample sample) {
  if (live != heroLive) {
   heroLive = live;
   routeBase = live && sample != null ? sample.remaining : -1;
   if (animationsEnabled()) {
    gaugeWrap.animate().cancel();
    gaugeWrap.setScaleX(.985f);
    gaugeWrap.setScaleY(.985f);
    gaugeWrap.animate().scaleX(1f).scaleY(1f).setDuration(420)
     .setInterpolator(new PathInterpolator(0.16f, 1f, 0.3f, 1f)).start();
   }
  }
  heroSection.setText(live ? R.string.hero_label_left
   : fresh && telemetry != null && telemetry.rangeKm() >= 0 ? R.string.hero_label_range
   : fresh && battery >= 0 ? R.string.hero_label_battery : R.string.hero_section_range);
  rangeRing.setLive(live);

  if (live && sample != null) {
   int minutes = sample.seconds > 0 ? Math.max(1, (sample.seconds + 59) / 60) : -1;
   String value;
   int unit;
   if (minutes > 0) {
    value = String.valueOf(minutes);
    unit = R.string.unit_min;
   } else if (sample.remaining > 0) {
    value = kmNumber(sample.remaining / 1000.0);
    unit = R.string.unit_km;
   } else {
    value = "·";
    unit = R.string.unit_min;
   }
   setValue(heroValue, value);
   heroUnit.setText(upper(getString(unit)));

   String eta = clock(sample.seconds);
   String left = sample.remaining > 0 ? formatKm(sample.remaining / 1000.0) : "";
   if (!eta.isEmpty() && !left.isEmpty()) {
    heroSub.setText(getString(R.string.hero_sub_arrival, eta, left));
   } else if (!left.isEmpty()) {
    heroSub.setText(getString(R.string.hero_sub_left, left));
   } else {
    heroSub.setText(getString(R.string.hero_sub_eta, eta.isEmpty() ? "·" : eta));
   }
   tint(heroSub, MUTED);

   if (routeBase <= 0 || sample.remaining > routeBase) routeBase = sample.remaining;
   float progress = routeBase <= 0 ? 0f : 1f - (float) sample.remaining / routeBase;
   rangeRing.setFraction(Math.max(0f, Math.min(1f, progress)));
   rangeRing.colors(ACCENT, BORDER);
   heroMargin.setVisibility(View.GONE);
   return;
  }

  double range = telemetry == null ? -1 : telemetry.rangeKm();
  if (fresh && range >= 0) {
   setValue(heroValue, kmNumber(range));
   heroUnit.setText(upper(getString(R.string.unit_km)));
   heroSub.setText(battery >= 0 ? getString(R.string.hero_sub_range, battery) : "");
   tint(heroSub, battery >= 0 && battery <= 15 ? DANGER : MUTED);
   rangeRing.setFraction(battery >= 0 ? battery / 100f : 0f);
  } else if (fresh && battery >= 0) {
   // Some models do not expose the range register; charge is the useful fallback.
   setValue(heroValue, String.valueOf(battery));
   heroUnit.setText(upper("%"));
   heroSub.setText(R.string.hero_sub_no_range);
   tint(heroSub, MUTED);
   rangeRing.setFraction(battery / 100f);
  } else {
   setValue(heroValue, "·");
   heroUnit.setText(upper(getString(R.string.unit_km)));
   heroSub.setText(connectedNow() ? R.string.hero_sub_wait : R.string.hero_sub_pair);
   tint(heroSub, MUTED);
   rangeRing.setFraction(0f);
  }
  rangeRing.colors(ACCENT, BORDER);
  if (fresh && battery >= 0 && battery <= 15) {
   heroMargin.setText(R.string.hero_battery_low);
   heroMargin.setVisibility(View.VISIBLE);
  } else {
   heroMargin.setVisibility(View.GONE);
  }
 }

 private boolean connectedNow() {
  return ConnectService.connected;
 }

 /** Arrival clock from seconds remaining, in the user's 12/24-hour preference. */
 private String clock(int seconds) {
  if (seconds <= 0) return "";
  java.util.Calendar at = java.util.Calendar.getInstance();
  at.add(java.util.Calendar.SECOND, seconds);
  String pattern = android.text.format.DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm";
  return new java.text.SimpleDateFormat(pattern, java.util.Locale.getDefault()).format(at.getTime());
 }

 /** Small, interruptible cross-slide for numbers that change while riding. */
 private void setValue(TextView view, String next) {
  CharSequence current = view.getText();
  if (current != null && current.toString().contentEquals(next)) return;
  if (!animationsEnabled()) {
   view.setText(next);
   return;
  }
  view.animate().cancel();
  final String value = next;
  view.animate().alpha(0f).translationY(-dp(6)).setDuration(90)
   .setInterpolator(easeOut()).withEndAction(() -> {
    view.setText(value);
    view.setTranslationY(dp(7));
    view.animate().alpha(1f).translationY(0f).setDuration(230)
     .setInterpolator(new PathInterpolator(0.23f, 1f, 0.32f, 1f)).start();
   }).start();
 }

 private void setArrow(int icon, int color) {
  if (icon == shownArrow) {
   heroArrow.set(icon, color);
   return;
  }
  shownArrow = icon;
  if (icon < 0 || !animationsEnabled()) {
   heroArrow.set(icon, color);
   return;
  }
  heroArrow.animate().cancel();
  heroArrow.animate().alpha(.35f).scaleX(.94f).scaleY(.94f).setDuration(80)
   .setInterpolator(easeOut()).withEndAction(() -> {
    heroArrow.set(icon, color);
    heroArrow.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(150)
     .setInterpolator(easeOut()).start();
   }).start();
 }

 private void render() {
  if (isFinishing()) return;
  boolean connected = ConnectService.connected;
  int state = ConnectService.state;
  boolean retrying = !connected && state == ConnectService.ERROR && ConnectService.instance != null;
  NinebotClient.Telemetry telemetry = ConnectService.telemetry;
  int battery = telemetry == null ? -1 : telemetry.batteryPercent();
  String model = modelName();

  // Status line (minimal)
  if (connected) {
   pill.setText(battery >= 0 ? getString(R.string.status_connected, model, battery)
    : getString(R.string.status_connected_unknown, model));
   tint(pill, ACCENT);
   pill.setBackground(null);
  } else if (state == ConnectService.PAIRING) {
   pill.setText(R.string.status_pairing_press);
   tint(pill, WARN);
   pill.setBackground(null);
  } else if (state == ConnectService.CONNECTING || retrying) {
   pill.setText(R.string.status_connecting);
   tint(pill, WARN);
   pill.setBackground(null);
  } else if (state == ConnectService.ERROR) {
   pill.setText(R.string.status_error);
   tint(pill, DANGER);
   pill.setBackground(null);
  } else {
   pill.setText(R.string.status_offline);
   tint(pill, MUTED);
   pill.setBackground(null);
  }

  if (connected) setStatusDot(ACCENT, false);
  else if (state == ConnectService.PAIRING || state == ConnectService.CONNECTING || retrying) setStatusDot(WARN, true);
  else if (state == ConnectService.ERROR) setStatusDot(DANGER, false);
  else setStatusDot(MUTED, false);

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

  boolean fresh = telemetry != null && System.currentTimeMillis() - telemetry.ts < 15000;
  boolean speedKnown = fresh && telemetry.speedKmh() >= 0;
  tint(speedValue, speedKnown ? TEXT : MUTED);
  setValue(speedValue, speedKnown ? String.valueOf(Math.round(telemetry.speedKmh())) : "·");
  batteryValue.setText(fresh && battery >= 0 ? battery + "%" : "–");
  tint(batteryValue, fresh && battery >= 0 && battery <= 15 ? DANGER : TEXT);
  tempValue.setText(!fresh || telemetry.temp < -40 || telemetry.temp > 1500 ? "–" : formatTemp(telemetry.temp));

  // Hero preview of exactly what the TFT receives.
  MapsState.Sample sample = MapsState.current;
  boolean listener = MapsState.listenerReady;
  boolean manual = ConnectService.manualActive;
  boolean live = connected && listener && ConnectService.armed && sample != null && !manual;

  // The centre is the answer to "how long / how far", not a speed repeat:
  // live route ETA and progress, otherwise estimated range and charge.
  rideHero(fresh, telemetry, battery, live, sample);
  int arrowColor = live ? ACCENT : MUTED;
  heroArrow.setVisibility(live ? View.VISIBLE : View.GONE);
  heroDistance.setVisibility(live ? View.VISIBLE : View.GONE);
  quickTips.setVisibility(!live && !hasLast() ? View.VISIBLE : View.GONE);

  heroEyebrow.setText(R.string.hero_eyebrow);
  tint(heroEyebrow, live ? ACCENT : MUTED);
  previewState.setText(upper(live ? getString(R.string.preview_live)
   : connected ? getString(R.string.preview_idle) : getString(R.string.preview_off)));
  tint(previewState, live ? ACCENT : MUTED);
  int border = live ? 0x66FF1B12 : BORDER;
  if (previewStroke != border) animatePreviewBorder(border);

  if (manual) {
   heroArrow.set(-1, ACCENT);
   heroDistance.setText("");
   heroRoad.setText(R.string.hero_manual);
   heroMeta.setText(R.string.advanced_mode);
   heroProvider.setText(R.string.google_maps_ready);
   tint(heroProvider, MUTED);
  } else if (!connected) {
   heroArrow.set(-1, MUTED);
   heroDistance.setText("");
   heroRoad.setText(R.string.hero_connect);
   heroMeta.setText(R.string.hero_connect_sub);
   heroProvider.setText(state == ConnectService.ERROR && !retrying ? getString(R.string.status_error) : "");
   tint(heroProvider, DANGER);
  } else if (!listener) {
   heroArrow.set(-1, WARN);
   heroDistance.setText("");
   heroRoad.setText(R.string.notifications_off);
   heroMeta.setText(R.string.notifications_off_sub);
   heroProvider.setText(R.string.google_maps_off);
   tint(heroProvider, WARN);
  } else if (!ConnectService.armed) {
   heroArrow.set(-1, MUTED);
   heroDistance.setText("");
   heroRoad.setText(R.string.hero_paused);
   heroMeta.setText(R.string.hero_paused_sub);
   heroProvider.setText(R.string.google_maps_ready);
   tint(heroProvider, MUTED);
  } else if (sample == null) {
   heroArrow.set(-1, MUTED);
   heroDistance.setText("");
   heroRoad.setText(R.string.hero_waiting);
   heroMeta.setText(R.string.hero_waiting_sub);
   heroProvider.setText(R.string.google_maps_ready);
   tint(heroProvider, MUTED);
  } else {
   setArrow(sample.icon, arrowColor);
   heroDistance.setText(sample.step <= 0 ? getString(R.string.hero_now) : formatDistance(sample.step));
   heroRoad.setText(sample.road == null || sample.road.isEmpty() ? getString(R.string.hero_follow) : sample.road);
   int minutes = Math.max(1, (sample.seconds + 59) / 60);
   heroMeta.setText(sample.distancePlaceholder
    ? getString(R.string.hero_minutes, minutes)
    : getString(R.string.hero_remaining, formatKm(sample.remaining / 1000.0), minutes));
   heroProvider.setText(R.string.google_maps_live);
   tint(heroProvider, ACCENT);
  }

  heroDistance.setTextColor(TEXT);
  heroRoad.setTextColor(TEXT);
  heroMeta.setTextColor(MUTED);

  if (connected != wasConnected) {
   wasConnected = connected;
   if (connected) ConnectService.log("UI: scooter connected.");
  }
 }

 private void animatePreviewBorder(int target) {
  int from = previewStroke;
  previewStroke = target;
  if (previewAnim != null) previewAnim.cancel();
  GradientDrawable bg = shape(SURFACE, 18, from);
  previewCard.setBackground(bg);
  if (!animationsEnabled()) { bg.setStroke(dp(1), target); return; }
  previewAnim = ValueAnimator.ofObject(new ArgbEvaluator(), from, target);
  previewAnim.setDuration(360);
  previewAnim.setInterpolator(easeOut());
  previewAnim.addUpdateListener(a -> bg.setStroke(dp(1), (int) a.getAnimatedValue()));
  previewAnim.start();
 }

 private void setStatusDot(int color, boolean pulse) {
  if (statusDot == null) return;
  if (statusDotColor != color) {
   statusDotColor = color;
   statusDot.setBackground(shape(color, 4, 0));
  }
  boolean animate = pulse && animationsEnabled();
  if (animate && pulseAnim == null) {
   pulseAnim = ValueAnimator.ofFloat(1f, .3f);
   pulseAnim.setDuration(760);
   pulseAnim.setRepeatMode(ValueAnimator.REVERSE);
   pulseAnim.setRepeatCount(ValueAnimator.INFINITE);
   pulseAnim.setInterpolator(new PathInterpolator(.4f, 0f, .6f, 1f));
   pulseAnim.addUpdateListener(a -> statusDot.setAlpha((float) a.getAnimatedValue()));
   pulseAnim.start();
  } else if (!animate && pulseAnim != null) {
   pulseAnim.cancel();
   pulseAnim = null;
   statusDot.setAlpha(1f);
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
  TextView speed = bigMetric(top, getString(R.string.telem_speed), "–", getString(R.string.unit_kmh));
  TextView battery = bigMetric(top, getString(R.string.telem_battery), "–", "%");
  TextView range = bigMetric(top, getString(R.string.telem_range), "–", getString(R.string.unit_km));

  addTo(body, divider(), 12);

  TextView temp = detailRow(body, getString(R.string.telem_temp));
  TextView trip = detailRow(body, getString(R.string.telem_total));
  TextView model = detailRow(body, getString(R.string.live_model));
  TextView updated = detailRow(body, getString(R.string.live_updated));

  TextView note = text(getString(R.string.live_note), 12, MUTED, null);
  LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-1, -2);
  nlp.topMargin = dp(16);
  body.addView(note, nlp);

  Sheet dialog = new Sheet(this, getString(R.string.live_title), body, getString(R.string.close), look());
  Runnable update = () -> {
   NinebotClient.Telemetry t = ConnectService.telemetry;
   speed.setText(t == null || t.speedKmh() < 0 ? "–" : String.valueOf(Math.round(t.speedKmh())));
   battery.setText(t == null || t.batteryPercent() < 0 ? "–" : String.valueOf(t.batteryPercent()));
   range.setText(t == null || t.rangeKm() < 0 ? "–" : kmNumber(t.rangeKm()));
   temp.setText(t == null || t.temp < -40 || t.temp > 1500 ? "–" : formatTemp(t.temp));
   trip.setText(t == null || t.tripKm() < 0 ? "–" : formatKm(t.tripKm()));
   model.setText(modelName());
   updated.setText(t == null || t.ts <= 0 ? "–" : new java.text.SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new java.util.Date(t.ts)));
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
  TextView v = text(value, 32, TEXT, display());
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
  TextView v = text("–", 14, TEXT, medium());
  v.setGravity(Gravity.END);
  row.addView(v);
  return v;
 }

 // ── Settings ────────────────────────────────────────────────────────────

 private void showSettings() {
  LinearLayout body = vertical();
  body.setPadding(dp(20), dp(8), dp(20), dp(4));

  String currentLang = getSharedPreferences("g3", MODE_PRIVATE).getString("lang", "en");
  String langLabel = getString(R.string.lang_system);
  for (int i = 0; i < LANG_CODES.length; i++) {
   if (LANG_CODES[i].equals(currentLang) && i > 0) langLabel = LANG_NAMES[i];
   if (LANG_CODES[i].equals(currentLang) && i == 0) langLabel = getString(R.string.lang_system);
  }

  settingsRow(body, getString(R.string.settings_vehicle), getString(R.string.settings_group_scooter_sub), this::showSettingsScooter);
  settingsRow(body, getString(R.string.display_title), getString(R.string.settings_group_display_sub), this::showSettingsDisplay);
  settingsRow(body, getString(R.string.lang_title), langLabel, this::showSettingsLanguage);
  settingsRow(body, getString(R.string.adv_title), getString(R.string.settings_group_advanced_sub), this::showSettingsAdvanced);
  settingsRow(body, getString(R.string.about_title), getString(R.string.settings_group_about_sub), this::showSettingsAbout);

  showSheet(getString(R.string.settings), body, getString(R.string.close));
 }

 private void settingsRow(LinearLayout parent, String title, String sub, Runnable action) {
  LinearLayout row = new LinearLayout(this);
  row.setGravity(Gravity.CENTER_VERTICAL);
  row.setPadding(dp(6), dp(16), dp(6), dp(16));
  row.setBackground(pressable(0x00000000, 12, 0, TEXT));
  row.setClickable(true);
  row.setFocusable(true);
  row.setOnClickListener(v -> { haptic(); action.run(); });
  LinearLayout texts = vertical();
  row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
  texts.addView(text(title, 16, TEXT, medium()));
  addTo(texts, text(sub, 11.5f, MUTED, null), 3);
  TextView chevron = text("›", 22, MUTED, null);
  chevron.setPadding(dp(10), 0, dp(2), 0);
  row.addView(chevron);
  parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
  View line = new View(this);
  line.setBackgroundColor(BORDER);
  parent.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));
 }

 private void sheet(int titleRes, LinearLayout body) {
  body.setPadding(dp(20), dp(8), dp(20), dp(6));
  showSheet(getString(titleRes), body, getString(R.string.close));
 }

 private void showSheet(String title, View body, String closeLabel) {
  new Sheet(this, title, body, closeLabel, look()).show();
 }

 private Sheet.Look look() {
  Sheet.Look l = new Sheet.Look();
  l.surface = SURFACE;
  l.surface2 = SURFACE2;
  l.border = BORDER;
  l.text = TEXT;
  l.muted = MUTED;
  l.display = display();
  l.medium = medium();
  return l;
 }

 private void showSettingsScooter() {
  LinearLayout body = vertical();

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
  addTo(body, button(getString(R.string.action_guide), TONAL, () -> showGuide(false)), 14);

  sheet(R.string.settings_vehicle, body);
 }

 private void showSettingsDisplay() {
  LinearLayout body = vertical();

  section(body, getString(R.string.display_title));
  addTo(body, text(getString(R.string.display_note), 12, MUTED, null), 0);
  String lState = getString(MapsState.listenerReady ? R.string.display_status_active : R.string.display_status_inactive);
  String last = DisplayState.lastNotifCaptured == null || DisplayState.lastNotifCaptured.isEmpty() ? getString(R.string.display_status_none) : DisplayState.lastNotifCaptured;
  addTo(body, text(getString(R.string.display_status_line, lState, last), 11.5f, MUTED, null), 8);
  SharedPreferences dprefs = getSharedPreferences("g3", MODE_PRIVATE);
  boolean notifOn = dprefs.getBoolean("mirror_notif", false);
  boolean musicOn = dprefs.getBoolean("mirror_music", false);
  final int[] dur = {DisplayState.clampSeconds(dprefs.getInt("notif_seconds", 5))};
  LinearLayout notifRow = toggleRow(getString(R.string.display_notif_title), getString(R.string.display_notif_sub), notifOn, checked -> {
   dprefs.edit().putBoolean("mirror_notif", checked).apply();
   DisplayState.load(MainActivity.this);
  });
  addTo(body, notifRow, 10);
  final int[] filterMode = {dprefs.getInt("notif_filter_mode", 0) == 1 ? 1 : 0};
  final TextView[] filterValue = new TextView[1];
  LinearLayout filterRow = new LinearLayout(this);
  filterRow.setGravity(Gravity.CENTER_VERTICAL);
  filterRow.setPadding(0, dp(10), 0, dp(10));
  LinearLayout filterTexts = vertical();
  filterRow.addView(filterTexts, new LinearLayout.LayoutParams(0, -2, 1));
  filterTexts.addView(text(getString(R.string.display_filter_title), 14, TEXT, medium()));
  filterTexts.addView(text(getString(R.string.display_filter_sub), 11.5f, MUTED, null));
  filterValue[0] = text(filterModeLabel(filterMode[0]) + "  ›", 12, ACCENT, medium());
  filterValue[0].setPadding(dp(10), dp(7), dp(2), dp(7));
  filterRow.addView(filterValue[0]);
  filterRow.setClickable(true);
  filterRow.setOnClickListener(v -> {
   filterMode[0] = filterMode[0] == 1 ? 0 : 1;
   dprefs.edit().putInt("notif_filter_mode", filterMode[0]).putBoolean("mirror_notif_msg_only", filterMode[0] == 1).apply();
   DisplayState.load(MainActivity.this);
   filterValue[0].setText(filterModeLabel(filterMode[0]));
  });
  addTo(body, filterRow, 8);
  LinearLayout musicRow = toggleRow(getString(R.string.display_music_title), getString(R.string.display_music_sub), musicOn, checked -> {
   dprefs.edit().putBoolean("mirror_music", checked).apply();
   DisplayState.load(MainActivity.this);
  });
  addTo(body, musicRow, 8);
  LinearLayout durRow = new LinearLayout(this);
  durRow.setGravity(Gravity.CENTER_VERTICAL);
  durRow.setPadding(0, dp(14), 0, dp(2));
  body.addView(durRow);
  LinearLayout durTexts = vertical();
  durRow.addView(durTexts, new LinearLayout.LayoutParams(0, -2, 1));
  durTexts.addView(text(getString(R.string.display_duration_title), 14, TEXT, medium()));
  TextView durLabel = text(getString(R.string.display_duration_sub, dur[0]), 11.5f, MUTED, null);
  durLabel.setMaxLines(3);
  addTo(durTexts, durLabel, 2);

  TextView value = text(dur[0] + " s", 14, TEXT, medium());
  value.setGravity(Gravity.CENTER);
  value.setMinWidth(dp(44));
  value.setPadding(dp(4), 0, dp(4), 0);

  Runnable refreshDuration = () -> {
   durLabel.setText(getString(R.string.display_duration_sub, dur[0]));
   value.setText(dur[0] + " s");
  };
  TextView minus = smallAction("−", () -> {
   dur[0] = DisplayState.clampSeconds(dur[0] - 1);
   dprefs.edit().putInt("notif_seconds", dur[0]).apply();
   DisplayState.load(MainActivity.this);
   refreshDuration.run();
  });
  TextView plus = smallAction("+", () -> {
   dur[0] = DisplayState.clampSeconds(dur[0] + 1);
   dprefs.edit().putInt("notif_seconds", dur[0]).apply();
   DisplayState.load(MainActivity.this);
   refreshDuration.run();
  });
  LinearLayout stepper = new LinearLayout(this);
  stepper.setGravity(Gravity.CENTER_VERTICAL);
  stepper.addView(minus);
  stepper.addView(value);
  stepper.addView(plus);
  durRow.addView(stepper);

  sheet(R.string.display_title, body);
 }

 private void showSettingsLanguage() {
  LinearLayout body = vertical();
  LinearLayout languages = new LinearLayout(this);
  languages.setOrientation(LinearLayout.VERTICAL);
  body.addView(languages);
  String current = getSharedPreferences("g3", MODE_PRIVATE).getString("lang", "en");
  for (int i = 0; i < LANG_CODES.length; i++) {
   final String code = LANG_CODES[i];
   String label = code.equals("system") ? getString(R.string.lang_system) : LANG_NAMES[i];
   boolean selected = code.equals(current);
   LinearLayout row = new LinearLayout(this);
   row.setGravity(Gravity.CENTER_VERTICAL);
   row.setPadding(dp(6), dp(14), dp(6), dp(14));
   row.setBackground(pressable(0x00000000, 12, 0, TEXT));
   row.setClickable(true);
   row.setOnClickListener(v -> { haptic(); setLanguage(code); });
   TextView name = text(label, 16, selected ? ACCENT : TEXT, selected ? medium() : null);
   row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
   if (selected) row.addView(text("✓", 15, ACCENT, medium()));
   languages.addView(row, new LinearLayout.LayoutParams(-1, -2));
   View line = new View(this);
   line.setBackgroundColor(BORDER);
   languages.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));
  }
  sheet(R.string.lang_title, body);
 }

 private void showSettingsAdvanced() {
  LinearLayout body = vertical();
  addTo(body, button(getString(R.string.adv_log), TONAL, () -> {
   clip("Steer log", ConnectService.logs());
   toast(getString(R.string.adv_log_copied));
  }), 8);
  addTo(body, button(getString(R.string.adv_diag), TONAL, () -> {
   clip("Steer Maps diagnostic", MapsState.diagnostic);
   toast(getString(R.string.adv_diag_copied));
  }), 8);
  addTo(body, button(getString(R.string.adv_dump), TONAL, () -> {
   clip("Steer raw Maps notification", MapsState.diagnostic);
   toast(getString(R.string.adv_dump_copied));
  }), 8);
  addTo(body, button(getString(R.string.adv_test), TONAL, () -> {
   ConnectService service = ConnectService.instance;
   if (service == null || !ConnectService.connected) notice(getString(R.string.connect_first));
   else { service.displayTest(); toast(getString(R.string.send_test)); }
  }), 8);
  addTo(body, button(getString(R.string.adv_test_notif), TONAL, () -> {
   ConnectService service = ConnectService.instance;
   if (service == null || !ConnectService.connected) notice(getString(R.string.connect_first));
   else { service.testNotifOverlay(); toast(getString(R.string.send_test)); }
  }), 8);
  addTo(body, button(getString(R.string.adv_test_music), TONAL, () -> {
   ConnectService service = ConnectService.instance;
   if (service == null || !ConnectService.connected) notice(getString(R.string.connect_first));
   else { service.testMusicOverlay(); toast(getString(R.string.send_test)); }
  }), 8);
  addTo(body, button(getString(R.string.adv_manual), TONAL, this::manualDialog), 8);
  sheet(R.string.adv_title, body);
 }

 private void showSettingsAbout() {
  LinearLayout body = vertical();
  addTo(body, text(getString(R.string.about_version), 14, TEXT, medium()), 4);
  addTo(body, text(getString(R.string.about_disclaimer), 12.5f, TEXT, null), 8);
  addTo(body, text(getString(R.string.about_body), 12, MUTED, null), 10);
  addTo(body, text(getString(R.string.about_legal), 11.5f, MUTED, null), 10);
  addTo(body, text(getString(R.string.about_limits), 11.5f, MUTED, null), 10);

  LinearLayout row1 = new LinearLayout(this);
  row1.setPadding(0, dp(16), 0, 0);
  body.addView(row1);
  addCell(row1, button(getString(R.string.action_guide), TONAL, () -> showGuide(false)));
  addCell(row1, button(getString(R.string.action_open_maps), TONAL, this::openMaps));
  LinearLayout row2 = new LinearLayout(this);
  row2.setPadding(0, dp(8), 0, 0);
  body.addView(row2);
  addCell(row2, button(getString(R.string.action_privacy), TONAL, this::showPrivacy));
  addTo(body, button(getString(R.string.action_reset), OUTLINE_DANGER, this::confirmReset), 10);

  sheet(R.string.about_title, body);
 }

 private void section(LinearLayout parent, String label) {
  LinearLayout row = new LinearLayout(this);
  row.setGravity(Gravity.CENTER_VERTICAL);
  View rule = new View(this);
  rule.setBackgroundColor(ACCENT);
  row.addView(rule, new LinearLayout.LayoutParams(dp(16), dp(2)));
  TextView title = text(upper(label), 10.5f, MUTED, medium());
  title.setLetterSpacing(0.18f);
  LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
  tlp.leftMargin = dp(8);
  row.addView(title, tlp);
  LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
  lp.topMargin = dp(24);
  lp.bottomMargin = dp(8);
  parent.addView(row, lp);
 }

 private TextView dialogTitle(String value) {
  TextView title = text(value, 24, TEXT, display());
  title.setIncludeFontPadding(false);
  title.setLetterSpacing(0.01f);
  title.setPadding(dp(24), dp(22), dp(24), dp(6));
  return title;
 }

 private void permissionRow(LinearLayout parent, String title, String sub, boolean granted, String action, Runnable run) {
  LinearLayout row = new LinearLayout(this);
  row.setGravity(Gravity.CENTER_VERTICAL);
  row.setPadding(dp(6), dp(8), dp(6), dp(8));
  row.setBackground(pressable(0x00000000, 12, 0, TEXT));
  row.setClickable(true);
  parent.addView(row);
  LinearLayout texts = vertical();
  row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
  texts.addView(text(title, 14, TEXT, medium()));
  texts.addView(text(sub, 11.5f, MUTED, null));
  TextView state = text(granted ? getString(R.string.setup_granted) : action, 12,
   granted ? SUCCESS : ACCENT, medium());
  state.setPadding(dp(10), dp(10), dp(2), dp(10));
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

  scanDialog = new Sheet(this, getString(R.string.scan_title), body, getString(R.string.cancel), look());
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
  TextView icon = text(isG3(name) ? "G3" : ninebot ? "NB" : "?", 12, ACCENT, bold());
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

  AlertDialog dialog = new AlertDialog.Builder(this).setCustomTitle(dialogTitle(getString(R.string.manual_title))).setView(wrapScroll(form))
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
  LinearLayout body = vertical();
  body.setPadding(dp(20), dp(4), dp(20), dp(4));
  addTo(body, text(getString(R.string.privacy_body), 13.5f, MUTED, null), 0);
  showSheet(getString(R.string.action_privacy), body, getString(R.string.close));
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
  page.addView(text(getString(R.string.intro_choose_lang), 27, TEXT, display()));
  addTo(page, text(getString(R.string.intro_choose_lang_sub), 13.5f, MUTED, null), 8);
  LinearLayout list = vertical();
  LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
  lp.topMargin = dp(18);
  page.addView(list, lp);
  String[][] langs = {{"system", getString(R.string.lang_system)}, {"fr","Français"}, {"en","English"}, {"de","Deutsch"}, {"es","Español"}, {"it","Italiano"}};
  final String[] current = {p.getString("lang", "en")};
  for (String[] lang : langs) {
   boolean selected = lang[0].equals(current[0]);
   LinearLayout row = new LinearLayout(this);
   row.setGravity(Gravity.CENTER_VERTICAL);
   row.setPadding(dp(2), dp(15), dp(2), dp(15));
   row.setClickable(true);
   TextView name = text(lang[1], 16, selected ? ACCENT : TEXT, selected ? medium() : null);
   row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
   if (selected) row.addView(text("✓", 15, ACCENT, medium()));
   list.addView(row, new LinearLayout.LayoutParams(-1, -2));
   View line = new View(this);
   line.setBackgroundColor(BORDER);
   list.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));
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
  android.widget.ImageView logo = new android.widget.ImageView(this);
  logo.setImageResource(R.drawable.ic_launcher_foreground);
  logo.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
  page.addView(logo, new LinearLayout.LayoutParams(dp(112), dp(112)));
  addTo(page, text(getString(R.string.intro_welcome_title), 27, TEXT, display()), 18);
  TextView body = text(getString(R.string.intro_welcome_body), 15, MUTED, null);
  body.setGravity(Gravity.CENTER);
  addTo(page, body, 10);
  return page;
 }

 private View introTerms() {
  LinearLayout page = vertical();
  page.addView(text(getString(R.string.intro_terms_title), 25, TEXT, display()));
  addTo(page, text(getString(R.string.intro_terms_body), 13.5f, MUTED, null), 14);
  return page;
 }

 private View introHow() {
  LinearLayout page = vertical();
  page.addView(text(getString(R.string.intro_how_title), 25, TEXT, display()));
  addTo(page, howCard("1", getString(R.string.guide_1_title), getString(R.string.intro_how_1)), 16);
  addTo(page, howCard("2", getString(R.string.guide_2_title), getString(R.string.intro_how_2)), 10);
  addTo(page, howCard("3", getString(R.string.guide_3_title), getString(R.string.intro_how_3)), 10);
  return page;
 }

 private View howCard(String n, String title, String body) {
  LinearLayout row = new LinearLayout(this);
  row.setPadding(0, dp(6), 0, dp(14));
  row.setGravity(Gravity.TOP);
  TextView badge = text(n, 20, ACCENT, display());
  badge.setIncludeFontPadding(false);
  row.addView(badge, new LinearLayout.LayoutParams(dp(38), -2));
  LinearLayout texts = vertical();
  LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
  lp.leftMargin = dp(8);
  row.addView(texts, lp);
  texts.addView(text(title, 15, TEXT, medium()));
  addTo(texts, text(body, 12.5f, MUTED, null), 3);
  return row;
 }

 private void showGuide(boolean firstLaunch) {
  // Keep settings "Guide" simple and non-blocking.
  showIntroGuideDialog();
 }

 private void showIntroGuideDialog() {
  LinearLayout body = vertical();
  body.setPadding(dp(20), dp(4), dp(20), dp(4));
  addTo(body, howCard("1", getString(R.string.guide_1_title), getString(R.string.intro_how_1)), 8);
  addTo(body, howCard("2", getString(R.string.guide_2_title), getString(R.string.intro_how_2)), 10);
  addTo(body, howCard("3", getString(R.string.guide_3_title), getString(R.string.intro_how_3)), 10);
  addTo(body, howCard("4", getString(R.string.display_title), getString(R.string.display_note)), 10);
  addTo(body, howCard("!", getString(R.string.guide_warn_title), getString(R.string.guide_warn_body)), 10);
  showSheet(getString(R.string.intro_how_title), body, getString(R.string.close));
 }

 private interface BoolAction { void run(boolean value); }

 private String filterModeLabel(int mode) {
  if (mode == 1) return getString(R.string.display_filter_msg);
  return getString(R.string.display_filter_all);
 }

 private String appLabel(String pkg) {
  try {
   android.content.pm.PackageManager pm = getPackageManager();
   android.content.pm.ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
   CharSequence l = pm.getApplicationLabel(ai);
   String name = l == null ? "" : l.toString().trim();
   if (!name.isEmpty()) return name;
  } catch (Exception ignored) {}
  if (pkg == null) return "";
  int dot = pkg.lastIndexOf('.');
  return dot >= 0 ? pkg.substring(dot + 1) : pkg;
 }

 private void loadPhoneAppsIntoSeen() {
  try {
   android.content.pm.PackageManager pm = getPackageManager();
   android.content.Intent intent = new android.content.Intent(android.content.Intent.ACTION_MAIN, null);
   intent.addCategory(android.content.Intent.CATEGORY_LAUNCHER);
   java.util.List<android.content.pm.ResolveInfo> apps = pm.queryIntentActivities(intent, 0);
   java.util.LinkedHashSet<String> next = new java.util.LinkedHashSet<>(DisplayState.notifSeenPkgs);
   for (android.content.pm.ResolveInfo ri : apps) {
    if (ri == null || ri.activityInfo == null) continue;
    String pkg = ri.activityInfo.packageName;
    if (pkg == null || pkg.isEmpty()) continue;
    if (pkg.equals(getPackageName())) continue;
    next.add(pkg);
   }
   // keep manageable size, prefer newest additions at end
   while (next.size() > 80) { String first = next.iterator().next(); next.remove(first); }
   DisplayState.notifSeenPkgs = next;
   getSharedPreferences("g3", MODE_PRIVATE).edit().putStringSet("notif_seen_pkgs", new java.util.HashSet<>(next)).apply();
  } catch (Exception e) { notice(ConnectService.message(e)); }
 }

 private LinearLayout toggleRow(String title, String sub, boolean initial, final BoolAction onChange) {
  LinearLayout row = new LinearLayout(this);
  row.setGravity(Gravity.CENTER_VERTICAL);
  row.setPadding(0, dp(10), 0, dp(10));
  LinearLayout texts = vertical();
  row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
  texts.addView(text(title, 14, TEXT, medium()));
  texts.addView(text(sub, 11.5f, MUTED, null));
  android.widget.Switch sw = new android.widget.Switch(this);
  sw.setChecked(initial);
  sw.setOnCheckedChangeListener((b, checked) -> onChange.run(checked));
  row.addView(sw);
  return row;
 }

 private TextView smallAction(String label, Runnable action) {
  TextView t = text(label, 18, ACCENT, display());
  t.setGravity(Gravity.CENTER);
  t.setIncludeFontPadding(false);
  t.setBackground(pressable(SURFACE2, 12, BORDER, TEXT));
  t.setClickable(true);
  t.setFocusable(true);
  t.setOnClickListener(v -> { haptic(); action.run(); });
  LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(40), dp(40));
  lp.rightMargin = dp(2);
  t.setLayoutParams(lp);
  return t;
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
   root.setPadding(dp(22), dp(14), dp(22), dp(14));
   root.setClickable(true);
   root.setFocusable(true);
   title = text("", 21, TEXT, display());
   title.setGravity(Gravity.CENTER);
   title.setLetterSpacing(0.04f);
   title.setIncludeFontPadding(false);
   root.addView(title);
   sub = text("", 11.5f, MUTED, medium());
   sub.setGravity(Gravity.CENTER);
   sub.setLetterSpacing(0.01f);
   LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
   lp.topMargin = dp(4);
   root.addView(sub, lp);
   this.style(style);
   root.setOnTouchListener((v, event) -> {
    int action = event.getActionMasked();
    if (action == MotionEvent.ACTION_DOWN) {
     if (animationsEnabled()) v.animate().scaleX(.97f).scaleY(.97f)
      .setDuration(120).setInterpolator(easeOut()).start();
    } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
     if (animationsEnabled()) v.animate().scaleX(1f).scaleY(1f)
      .setDuration(160).setInterpolator(easeOut()).start();
    }
    return false;
   });
  }

  void set(String titleText, String subText) {
   String next = titleText == null ? "" : titleText.toUpperCase(Locale.getDefault());
   if (!next.contentEquals(title.getText())) {
    title.animate().cancel();
    if (animationsEnabled() && title.getAlpha() > .95f) {
     title.animate().alpha(0f).translationY(-dp(5)).setDuration(90)
      .setInterpolator(easeOut()).withEndAction(() -> {
       title.setText(next);
       title.setTranslationY(dp(5));
       title.animate().alpha(1f).translationY(0f).setDuration(150)
        .setInterpolator(easeOut()).start();
      }).start();
    } else {
     title.setText(next);
    }
   }
   sub.setText(subText);
  }

  void style(int style) {
   int fill, fg, subColor, line = 0;
   switch (style) {
    case OUTLINE_DANGER: fill = 0x00000000; fg = DANGER; subColor = MUTED; line = 0x66FF1B12; break;
    case TONAL: fill = SURFACE; fg = TEXT; subColor = MUTED; break;
    default: fill = ACCENT; fg = 0xFFFFFFFF; subColor = 0xFFFFDAD6; break;
   }
   title.setTextColor(fg);
   sub.setTextColor(subColor);
   sub.setAlpha(style == PRIMARY ? .92f : 1f);
   root.setBackground(pressable(fill, 20, line, fg));
  }
 }

 private static boolean animationsEnabled() {
  return ValueAnimator.areAnimatorsEnabled();
 }

 private static PathInterpolator easeOut() {
  return new PathInterpolator(0.23f, 1f, 0.32f, 1f);
 }

 private void playEntrance() {
  if (!animationsEnabled()) return;
  int index = 0;
  for (View v : entrance) {
   if (v == null || v.getVisibility() == View.GONE) continue;
   float endAlpha = v.getAlpha();
   v.setAlpha(0f);
   v.setTranslationY(dp(10));
   v.animate().alpha(endAlpha).translationY(0f)
    .setStartDelay(Math.min(index * 26L, 240L))
    .setDuration(300)
    .setInterpolator(easeOut())
    .start();
   index++;
  }
  entrance.clear();
 }

 private void tint(TextView view, int color) {
  if (view == null) return;
  if (view.getCurrentTextColor() == color) return;
  if (!animationsEnabled()) { view.setTextColor(color); return; }
  Object tag = view.getTag();
  if (tag instanceof Integer && (Integer) tag == color) return;
  view.setTag(color);
  ValueAnimator previous = tintAnims.remove(view);
  if (previous != null) previous.cancel();
  ValueAnimator animator = ValueAnimator.ofObject(new ArgbEvaluator(), view.getCurrentTextColor(), color);
  tintAnims.put(view, animator);
  animator.setDuration(220);
  animator.setInterpolator(easeOut());
  animator.addUpdateListener(a -> view.setTextColor((int) a.getAnimatedValue()));
  animator.start();
 }

 /**
  * Instant press-down feedback: the surface starts shrinking on touch-down,
  * not after the click resolves, so the tap never feels dead.
  */
 private void press(View view) {
  if (!animationsEnabled()) return;
  view.setOnTouchListener((v, event) -> {
   switch (event.getActionMasked()) {
    case MotionEvent.ACTION_DOWN:
     v.animate().cancel();
     v.animate().scaleX(.99f).scaleY(.99f).setDuration(90).setInterpolator(easeOut()).start();
     break;
    case MotionEvent.ACTION_UP:
    case MotionEvent.ACTION_CANCEL:
     v.animate().scaleX(1f).scaleY(1f).setDuration(180).setInterpolator(easeOut()).start();
     break;
   }
   return false;
  });
 }

 private void haptic() {
  try { getWindow().getDecorView().performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); }
  catch (Exception ignored) {}
 }

 private void palette() {
  BG = 0xFF0B0C0D; SURFACE = 0xFF141619; SURFACE2 = 0xFF1B1E21;
  BORDER = 0xFF262A2E; BORDER_STRONG = 0xFF3A4046;
  TEXT = 0xFFF7F8F9; MUTED = 0xFF8A9197;
  ACCENT = 0xFFFF1B12; ACCENT_SOFT = 0xFF2A1210; ON_ACCENT = 0xFFFFFFFF;
  DANGER = 0xFFFF453A; DANGER_SOFT = 0xFF2A1210;
  SUCCESS = 0xFF4CD07D; SUCCESS_SOFT = 0xFF10251A;
  WARN = 0xFFFFB020; WARN_SOFT = 0xFF2A2110;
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

 private Typeface displayFace, mediumFace, boldFace;

 private Typeface display() {
  if (displayFace == null) displayFace = font(R.font.archivo_black, Typeface.DEFAULT_BOLD);
  return displayFace;
 }

 private Typeface medium() {
  if (mediumFace == null) mediumFace = font(R.font.inter_semibold, Typeface.DEFAULT_BOLD);
  return mediumFace;
 }

 private Typeface bold() {
  if (boldFace == null) boldFace = font(R.font.inter_bold, Typeface.DEFAULT_BOLD);
  return boldFace;
 }

 private Typeface font(int id, Typeface fallback) {
  try { return getResources().getFont(id); }
  catch (Exception e) { return fallback; }
 }

 private static String upper(String value) {
  return value == null ? "" : value.toUpperCase(Locale.getDefault());
 }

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

 private String kmNumber(double km) {
  return String.format(Locale.getDefault(), km < 10 ? "%.1f" : "%.0f", km);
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
