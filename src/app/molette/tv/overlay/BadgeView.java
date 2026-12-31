// SPDX-License-Identifier: MIT
package app.molette.tv.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import app.molette.tv.Prefs;

/** The round on its own, over a film: a button on the remote changed a sound mode. */
public final class BadgeView extends View {
    static final int SIZE = 60, TOP = 0, BOTTOM = 1, BAR = 2;
    private static final int[] CLEAR = {0, 20, 40, 60, 80, 100}; // how see-through all but its icons can be, in percent

    public final Ring ring = new Ring();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    public BadgeView(Context c) { super(c); }

    public static int spot(Context c) { return Prefs.of(c).getInt(Prefs.RING_SPOT, TOP); }

    public static int clear(Context c) { return Prefs.of(c).getInt(Prefs.RING_CLEAR, 20); }

    /** The next step of transparency, and after the last one the first. */
    public static int clearer(int now) {
        for (int each : CLEAR) if (each > now) return each;
        return CLEAR[0];
    }

    public static int gravity(Context c) {
        return spot(c) == BAR ? Spot.BAR.gravity(c) : Gravity.CENTER_HORIZONTAL | (spot(c) == TOP ? Gravity.TOP : Gravity.BOTTOM);
    }

    @Override protected void onDraw(Canvas c) {
        float x = getWidth() / 2f, y = getHeight() / 2f;
        ring.clear = clear(getContext());
        p.setColor((255 * (100 - ring.clear) / 100) << 24 | 0x131417);
        c.drawCircle(x, y, x, p);
        if (ring.draw(c, x, y, getWidth() * 0.8f)) postInvalidateOnAnimation();
    }
}
