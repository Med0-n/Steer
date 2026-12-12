package ch.scootnav.bridge;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.view.View;

/**
 * Draws the maneuver of a G3 navigation icon code (2–9, 11, 12, 15).
 *
 * The glyphs are Material Symbols Rounded arrows (Apache 2.0): clean, uniform and
 * readable at a glance, unlike a hand-plotted path. Left-hand roundabouts are the
 * mirrored right-hand glyph.
 */
final class TurnIcon extends View {
 private Drawable glyph;
 private int code = -1, color;
 private boolean mirror;

 TurnIcon(Context context) { super(context); }

 void set(int nextCode, int nextColor) {
  if (nextCode == code && nextColor == color) return;
  code = nextCode;
  color = nextColor;
  // Don't mirror roundabout code 12 in the preview: the TFT has its own glyph for
  // code 12 and mirroring made it look like a wrong left exit in the app.
  mirror = false;
  int res = resource(nextCode);
  glyph = res == 0 ? null : getContext().getDrawable(res);
  if (glyph != null) {
   glyph.mutate();
   glyph.setTint(color);
  }
  invalidate();
 }

 private static int resource(int icon) {
  switch (icon) {
   case 2: return R.drawable.ic_maneuver_2;
   case 3: return R.drawable.ic_maneuver_3;
   case 4: return R.drawable.ic_maneuver_4;
   case 5: return R.drawable.ic_maneuver_5;
   case 6: return R.drawable.ic_maneuver_6;
   case 7: return R.drawable.ic_maneuver_7;
   case 8: return R.drawable.ic_maneuver_8;
   case 9: return R.drawable.ic_maneuver_9;
   case 11:
   case 12:
    // App preview only: show a clean straight arrow for roundabout-through cases.
    // The actual Ninebot code (11/12) is still sent to the TFT unchanged.
    return R.drawable.ic_maneuver_9;
   case 15: return R.drawable.ic_maneuver_15;
   default: return 0; // unknown: draw nothing rather than a misleading arrow
  }
 }

 @Override protected void onDraw(Canvas c) {
  if (glyph == null) return;
  int size = Math.min(getWidth(), getHeight());
  if (size <= 0) return;
  // Inset keeps arrow tips from touching the view edge (was clipped at top).
  int inset = Math.round(size * 0.10f);
  int draw = size - inset * 2;
  int left = (getWidth() - draw) / 2;
  int top = (getHeight() - draw) / 2;
  glyph.setBounds(left, top, left + draw, top + draw);
  if (mirror) {
   c.save();
   c.scale(-1, 1, left + draw / 2f, top + draw / 2f);
   glyph.draw(c);
   c.restore();
  } else {
   glyph.draw(c);
  }
 }
}
