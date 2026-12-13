package ch.scootnav.bridge;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.PathInterpolator;

/**
 * Smooth 270-degree ring: battery charge when idle, route consumption when the
 * bridge is live. No ticks and no decorative needle: the arc itself is the data.
 * The value is animated and interruptible so updates never snap.
 */
final class RangeRing extends View {
 private static final float START = 135f;
 private static final float SWEEP = 270f;

 private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
 private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
 private final Paint progress = new Paint(Paint.ANTI_ALIAS_FLAG);
 private final Paint tip = new Paint(Paint.ANTI_ALIAS_FLAG);
 private final RectF oval = new RectF();

 private float displayed, target;
 private int accent = 0xFFFF1B12;
 private ValueAnimator animator;
 private ValueAnimator breathe;
 private boolean live;

 RangeRing(Context context) {
  super(context);
  float stroke = dp(10);
  track.setStyle(Paint.Style.STROKE);
  track.setStrokeCap(Paint.Cap.ROUND);
  track.setStrokeWidth(stroke);
  track.setColor(0xFF262A2E);

  glow.setStyle(Paint.Style.STROKE);
  glow.setStrokeCap(Paint.Cap.ROUND);
  glow.setStrokeWidth(stroke * 2.1f);
  glow.setColor(accent);
  glow.setAlpha(16);

  progress.setStyle(Paint.Style.STROKE);
  progress.setStrokeCap(Paint.Cap.ROUND);
  progress.setStrokeWidth(stroke);
  progress.setColor(accent);

  tip.setStyle(Paint.Style.FILL);
  tip.setColor(0xFFFFFFFF);
  tip.setAlpha(210);
 }

 void setFraction(float value) {
  value = Math.max(0f, Math.min(1f, value));
  if (Math.abs(value - target) < .002f) return;
  target = value;
  if (animator != null) animator.cancel();
  if (!ValueAnimator.areAnimatorsEnabled()) {
   displayed = value;
   invalidate();
   return;
  }
  animator = ValueAnimator.ofFloat(displayed, value);
  animator.setDuration(520);
  animator.setInterpolator(new PathInterpolator(0.16f, 1f, 0.3f, 1f));
  animator.addUpdateListener(a -> {
   displayed = (float) a.getAnimatedValue();
   invalidate();
  });
  animator.start();
 }

 /** A very soft "alive" glow only while navigation is being mirrored. */
 void setLive(boolean value) {
  if (live == value) return;
  live = value;
  if (breathe != null) {
   breathe.cancel();
   breathe = null;
  }
  if (value && ValueAnimator.areAnimatorsEnabled()) {
   breathe = ValueAnimator.ofInt(14, 40);
   breathe.setDuration(2400);
   breathe.setRepeatMode(ValueAnimator.REVERSE);
   breathe.setRepeatCount(ValueAnimator.INFINITE);
   breathe.setInterpolator(new PathInterpolator(.45f, 0f, .55f, 1f));
   breathe.addUpdateListener(a -> glow.setAlpha((int) a.getAnimatedValue()));
   breathe.start();
  } else {
   glow.setAlpha(value ? 26 : 16);
   invalidate();
  }
 }

 void colors(int color, int trackColor) {
  if (color == accent && trackColor == track.getColor()) return;
  accent = color;
  track.setColor(trackColor);
  progress.setColor(color);
  glow.setColor(color);
  invalidate();
 }

 @Override protected void onDraw(Canvas canvas) {
  float w = getWidth(), h = getHeight();
  float pad = dp(12);
  float size = Math.min(w, h) - pad * 2;
  float left = (w - size) / 2f, top = (h - size) / 2f;
  oval.set(left, top, left + size, top + size);

  canvas.drawArc(oval, START, SWEEP, false, track);
  if (displayed > 0.002f) {
   float sweep = SWEEP * displayed;
   canvas.drawArc(oval, START, sweep, false, glow);
   canvas.drawArc(oval, START, sweep, false, progress);
   // A small bright cap at the head of the arc: reads as a live needle tip.
   double angle = Math.toRadians(START + sweep);
   float radius = size / 2f;
   float cx = w / 2f + (float) Math.cos(angle) * radius;
   float cy = h / 2f + (float) Math.sin(angle) * radius;
   canvas.drawCircle(cx, cy, progress.getStrokeWidth() * 0.32f, tip);
  }
 }

 private float dp(float value) {
  return value * getResources().getDisplayMetrics().density;
 }
}
