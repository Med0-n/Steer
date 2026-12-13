package ch.scootnav.bridge;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Minimal sport gauge: a 270-degree arc with fine ticks. No text, the activity overlays it. */
final class SpeedGauge extends View {
 private static final float START = 135f;
 private static final float SWEEP = 270f;
 private static final int TICKS = 30;

 private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
 private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
 private final Paint progress = new Paint(Paint.ANTI_ALIAS_FLAG);
 private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
 private final Paint tickHot = new Paint(Paint.ANTI_ALIAS_FLAG);
 private final RectF oval = new RectF();

 private float speed, max = 30f;
 private int accent = 0xFFFF1B12;
 private int line = 0xFF262A2E;
 private int muted = 0xFF5A6167;

 SpeedGauge(Context context) {
  super(context);
  track.setStyle(Paint.Style.STROKE);
  track.setStrokeCap(Paint.Cap.ROUND);
  track.setStrokeWidth(dp(7));
  track.setColor(line);

  glow.setStyle(Paint.Style.STROKE);
  glow.setStrokeCap(Paint.Cap.ROUND);
  glow.setStrokeWidth(dp(16));
  glow.setColor(accent);
  glow.setAlpha(28);

  progress.setStyle(Paint.Style.STROKE);
  progress.setStrokeCap(Paint.Cap.ROUND);
  progress.setStrokeWidth(dp(7));
  progress.setColor(accent);

  tick.setStrokeWidth(dp(1.5f));
  tick.setColor(muted);
  tickHot.setStrokeWidth(dp(2));
  tickHot.setColor(accent);
 }

 void setSpeed(float value) {
  if (Math.abs(value - speed) < .05f) return;
  speed = Math.max(0f, value);
  invalidate();
 }

 void setMax(float value) {
  if (value > 0) max = value;
 }

 void colors(int accentColor, int trackColor, int tickColor) {
  accent = accentColor;
  line = trackColor;
  muted = tickColor;
  track.setColor(line);
  progress.setColor(accent);
  glow.setColor(accent);
  tick.setColor(muted);
  tickHot.setColor(accent);
  invalidate();
 }

 @Override protected void onDraw(Canvas canvas) {
  float w = getWidth(), h = getHeight();
  float stroke = dp(7);
  float pad = stroke + dp(10);
  float size = Math.min(w, h) - pad * 2;
  float left = (w - size) / 2f, top = (h - size) / 2f;
  oval.set(left, top, left + size, top + size);

  canvas.drawArc(oval, START, SWEEP, false, track);

  float p = Math.min(1f, max <= 0 ? 0f : speed / max);
  if (p > 0.002f) {
   canvas.drawArc(oval, START, SWEEP * p, false, glow);
   canvas.drawArc(oval, START, SWEEP * p, false, progress);
  }

  float cx = w / 2f, cy = h / 2f, radius = size / 2f;
  float inner = radius - stroke - dp(13);
  for (int i = 0; i <= TICKS; i++) {
   float angle = (float) Math.toRadians(START + SWEEP * i / TICKS);
   boolean major = i % 5 == 0;
   float from = inner - dp(major ? 9 : 4);
   float cos = (float) Math.cos(angle), sin = (float) Math.sin(angle);
   canvas.drawLine(cx + cos * from, cy + sin * from,
    cx + cos * inner, cy + sin * inner, major ? tickHot : tick);
  }
 }

 private float dp(float value) {
  return value * getResources().getDisplayMetrics().density;
 }
}
