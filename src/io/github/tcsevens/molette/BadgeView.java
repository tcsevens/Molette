// SPDX-License-Identifier: MIT
package io.github.tcsevens.molette;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;

/** The round on its own, over a film: a button on the remote changed a sound mode. */
final class BadgeView extends View {
    static final int SIZE = 60, TOP = 0, BOTTOM = 1, BAR = 2;
    static final int[] CLEAR = {0, 20, 40, 60, 80, 100}; // how see-through all but its icons can be, in percent

    final Ring ring = new Ring();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    BadgeView(Context c) { super(c); }

    static int spot(Context c) { return VolumeService.prefs(c).getInt("ringSpot", TOP); }

    static int clear(Context c) { return VolumeService.prefs(c).getInt("ringClear", 20); }

    static int gravity(Context c) {
        return spot(c) == BAR ? Spot.gravity(c) : Gravity.CENTER_HORIZONTAL | (spot(c) == TOP ? Gravity.TOP : Gravity.BOTTOM);
    }

    @Override protected void onDraw(Canvas c) {
        float x = getWidth() / 2f, y = getHeight() / 2f;
        ring.clear = clear(getContext());
        p.setColor((255 * (100 - ring.clear) / 100) << 24 | 0x131417);
        c.drawCircle(x, y, x, p);
        if (ring.draw(c, x, y, getWidth() * 0.8f)) postInvalidateOnAnimation();
    }
}
