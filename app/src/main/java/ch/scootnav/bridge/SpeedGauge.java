package ch.scootnav.bridge;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.PathInterpolator;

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

 private float displayed, target, max = 30f;
 private ValueAnimator animator;
 private Listener listener;

 interface Listener { void onSpeed(float value); }

 void setListener(Listener value) { listener = value; }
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
  value = Math.max(0f, value);
  if (Math.abs(value - target) < .05f) return;
  target = value;
  if (animator != null) animator.cancel();
  if (!ValueAnimator.areAnimatorsEnabled()) {
   displayed = value;
   if (listener != null) listener.onSpeed(displayed);
   invalidate();
   return;
  }
  animator = ValueAnimator.ofFloat(displayed, value);
  animator.setDuration(340);
  animator.setInterpolator(new PathInterpolator(0.23f, 1f, 0.32f, 1f));
  animator.addUpdateListener(a -> {
   displayed = (float) a.getAnimatedValue();
   if (listener != null) listener.onSpeed(displayed);
   invalidate();
  });
  animator.start();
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

  float p = Math.min(1f, max <= 0 ? 0f : displayed / max);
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
