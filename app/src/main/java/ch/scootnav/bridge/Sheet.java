package ch.scootnav.bridge;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

/**
 * Bottom sheet with a real spring entrance, drag-to-dismiss and tap-outside.
 *
 * The point is ergonomics: titles and controls sit in the thumb zone, the sheet
 * tracks the finger while dragging, and it can always be thrown away downward
 * or closed with the fixed footer button, even when the body is long.
 */
final class Sheet extends Dialog {

 static final class Look {
  int surface, surface2, border, text, muted;
  Typeface display, medium;
 }

 private final float density;
 private final FrameLayout root;
 private final View scrim;
 private final LinearLayout panel;
 private final View header;
 private final ScrollView scroll;
 private TextView footer;

 private boolean closing;
 private boolean entered;

 Sheet(Context context, String title, View body, String closeLabel, Look look) {
  super(context, R.style.Theme_Steer_Sheet);
  density = context.getResources().getDisplayMetrics().density;

  setCanceledOnTouchOutside(false);

  root = new FrameLayout(context);
  scrim = new View(context);
  scrim.setBackgroundColor(0xFF000000);
  scrim.setAlpha(0f);
  scrim.setOnClickListener(v -> dismiss());
  root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));
  root.setOnClickListener(v -> dismiss());

  panel = new LinearLayout(context);
  panel.setOrientation(LinearLayout.VERTICAL);
  panel.setBackground(rounded(look.surface, 28));
  panel.setClipToOutline(true);
  panel.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
  panel.setElevation(dp(24));
  panel.setClickable(true);
  panel.setAlpha(0f);
  FrameLayout.LayoutParams panelLp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
  root.addView(panel, panelLp);

  header = buildHeader(context, title, look);
  panel.addView(header, new LinearLayout.LayoutParams(-1, -2));

  scroll = new ScrollView(context);
  scroll.setVerticalScrollBarEnabled(false);
  scroll.setClipToPadding(false);
  scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
  scroll.addView(body);
  panel.addView(scroll, new LinearLayout.LayoutParams(-1, -2));

  if (closeLabel != null && !closeLabel.isEmpty()) {
   TextView close = new TextView(context);
   close.setText(closeLabel.toUpperCase(Locale.getDefault()));
   close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
   close.setTextColor(look.text);
   close.setTypeface(look.medium);
   close.setLetterSpacing(0.12f);
   close.setGravity(Gravity.CENTER);
   close.setMinHeight(dp(52));
   close.setClickable(true);
   close.setFocusable(true);
   close.setBackground(ripple(look.surface2, 16, look.border, look.text));
   close.setOnClickListener(v -> dismiss());
   LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(-1, -2);
   closeLp.setMargins(dp(20), dp(4), dp(20), dp(16));
   panel.addView(close, closeLp);
   footer = close;
  }

  scroll.setAlpha(0f);
  scroll.setTranslationY(dp(14));
  if (footer != null) footer.setAlpha(0f);

  attachDrag();

  Window window = getWindow();
  if (window != null) {
   window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
   window.setWindowAnimations(0);
   window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
   window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
   window.setGravity(Gravity.BOTTOM);
   window.setStatusBarColor(0xFF050607);
   window.setNavigationBarColor(0xFF050607);
   window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
  }

  setContentView(root);
 }

 @Override protected void onStart() {
  super.onStart();
  Window window = getWindow();
  if (window != null) {
   window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
  }
  reveal();
 }

 private View buildHeader(Context context, String title, Look look) {
  LinearLayout headerBox = new LinearLayout(context);
  headerBox.setOrientation(LinearLayout.VERTICAL);

  View handle = new View(context);
  handle.setBackground(rounded(look.border, 3));
  LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(dp(38), dp(4));
  handleLp.gravity = Gravity.CENTER_HORIZONTAL;
  handleLp.topMargin = dp(10);
  headerBox.addView(handle, handleLp);

  TextView titleView = new TextView(context);
  titleView.setText(title);
  titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 25);
  titleView.setTextColor(look.text);
  titleView.setTypeface(look.display);
  titleView.setIncludeFontPadding(false);
  titleView.setLetterSpacing(0.01f);
  titleView.setPadding(dp(22), dp(14), dp(22), dp(8));
  headerBox.addView(titleView);
  return headerBox;
 }

 /** Runs once the sheet has been measured: size cap, then the entrance. */
 private void reveal() {
  if (entered) return;
  entered = true;
  root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
   @Override public boolean onPreDraw() {
    if (!root.getViewTreeObserver().isAlive()) return true;
    root.getViewTreeObserver().removeOnPreDrawListener(this);
    int max = Math.round(root.getHeight() * 0.9f);
    if (panel.getHeight() > max) {
     int overflow = panel.getHeight() - max;
     ViewGroup.LayoutParams panelLp = panel.getLayoutParams();
     panelLp.height = max;
     panel.setLayoutParams(panelLp);
     ViewGroup.LayoutParams scrollLp = scroll.getLayoutParams();
     scrollLp.height = Math.max(dp(120), scroll.getHeight() - overflow);
     scroll.setLayoutParams(scrollLp);
     panel.post(Sheet.this::enter);
    } else {
     enter();
    }
    return true;
   }
  });
 }

 private void enter() {
  if (!isShowing()) return;
  float from = Math.max(panel.getHeight(), dp(80));
  panel.setAlpha(1f);
  panel.setTranslationY(from);
  panel.animate().translationY(0f)
   .setDuration(420)
   .setInterpolator(new PathInterpolator(0.16f, 1f, 0.3f, 1f))
   .start();
  scrim.animate().alpha(0.72f).setDuration(240).start();
  scroll.animate().alpha(1f).translationY(0f)
   .setStartDelay(90).setDuration(300)
   .setInterpolator(new PathInterpolator(0.23f, 1f, 0.32f, 1f)).start();
  if (footer != null) {
   footer.animate().alpha(1f).setStartDelay(140).setDuration(260).start();
  }
 }

 @Override public void dismiss() {
  dismissWithVelocity(0f);
 }

 /**
  * Exit continues from the current position and keeps the finger's velocity,
  * so throwing the sheet down reads as one continuous motion.
  */
 private void dismissWithVelocity(float velocity) {
  if (closing) return;
  if (!isShowing() || !ValueAnimatorCompat.enabled()) {
   super.dismiss();
   return;
  }
  closing = true;
  panel.animate().cancel();
  scrim.animate().cancel();
  float from = panel.getTranslationY();
  float to = panel.getHeight() + dp(40);
  float speed = Math.max(900f, Math.abs(velocity));
  long duration = Math.max(150L, Math.min(300L, (long) ((to - from) / speed * 1000f)));
  android.animation.ValueAnimator anim = android.animation.ValueAnimator.ofFloat(from, to);
  anim.setDuration(duration);
  anim.setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f));
  anim.addUpdateListener(a -> {
   float y = (float) a.getAnimatedValue();
   panel.setTranslationY(y);
   scrim.setAlpha(Math.max(0f, 1f - y / to) * 0.72f);
  });
  anim.addListener(new android.animation.AnimatorListenerAdapter() {
   @Override public void onAnimationEnd(android.animation.Animator a) {
    closing = false;
    Sheet.super.dismiss();
   }
  });
  anim.start();
 }

 @Override public void cancel() {
  dismiss();
 }

 private void attachDrag() {
  header.setOnTouchListener(new View.OnTouchListener() {
   float startY;
   float startTranslation;
   boolean dragging;
   VelocityTracker tracker;

   @Override public boolean onTouch(View v, MotionEvent event) {
    switch (event.getActionMasked()) {
     case MotionEvent.ACTION_DOWN:
      startY = event.getRawY();
      startTranslation = panel.getTranslationY();
      dragging = false;
      tracker = VelocityTracker.obtain();
      if (tracker != null) tracker.addMovement(event);
      return true;
     case MotionEvent.ACTION_MOVE:
      if (tracker != null) tracker.addMovement(event);
      float dy = event.getRawY() - startY + startTranslation;
      if (!dragging && dy > dp(6)) dragging = true;
      if (dragging) {
       float value = Math.max(0f, dy);
       panel.setTranslationY(value);
       float height = Math.max(1f, panel.getHeight());
       scrim.setAlpha(Math.max(0f, 1f - value / height) * 0.72f);
      }
      return true;
     case MotionEvent.ACTION_UP:
     case MotionEvent.ACTION_CANCEL:
      float dyUp = panel.getTranslationY();
      float velocity = 0f;
      if (tracker != null) {
       tracker.addMovement(event);
       tracker.computeCurrentVelocity(1000);
       velocity = tracker.getYVelocity();
       tracker.recycle();
       tracker = null;
      }
      if (!dragging) return true;
      dragging = false;
      if (dyUp > panel.getHeight() * 0.28f || velocity > 900f) {
       panel.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
       dismissWithVelocity(velocity);
      } else {
       // Returning home is not a momentum gesture: settle without overshoot.
       panel.animate().translationY(0f)
        .setDuration(320)
        .setInterpolator(new PathInterpolator(0.16f, 1f, 0.3f, 1f))
        .start();
       scrim.animate().alpha(0.72f).setDuration(240).start();
      }
      return true;
     default:
      return false;
    }
   }
  });
 }

 private GradientDrawable rounded(int fill, int radius) {
  GradientDrawable g = new GradientDrawable();
  g.setColor(fill);
  float r = dp(radius);
  g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
  return g;
 }

 private Drawable ripple(int fill, int radius, int stroke, int ink) {
  GradientDrawable base = rounded(fill, radius);
  base.setStroke(dp(1), stroke);
  GradientDrawable mask = new GradientDrawable();
  mask.setColor(0xFFFFFFFF);
  mask.setCornerRadius(dp(radius));
  return new RippleDrawable(ColorStateList.valueOf((ink & 0xFFFFFF) | 0x33000000), base, mask);
 }

 private int dp(float value) {
  return Math.round(value * density);
 }

 private static final class ValueAnimatorCompat {
  static boolean enabled() {
   return android.animation.ValueAnimator.areAnimatorsEnabled();
  }
 }
}
