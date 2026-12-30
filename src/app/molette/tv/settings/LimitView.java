// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import app.molette.tv.Look;
import app.molette.tv.R;

/** The same sound on two scales: without a volume limit, and with it. */
final class LimitView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d = getResources().getDisplayMetrics().density;
    private final String title = getResources().getString(R.string.limit_same), without = getResources().getString(R.string.limit_without),
            with = getResources().getString(R.string.limit_with), loud = getResources().getString(R.string.limit_loud);
    private int before, after, limit = -1;

    LimitView(Context c) { super(c); }

    void set(int before, int after, int limit) {
        if (before == this.before && after == this.after && limit == this.limit) return;
        this.before = before;
        this.after = after;
        this.limit = limit;
        setContentDescription(without + " " + before + ", " + with + " " + after);
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        c.save();
        c.scale(d, d);
        float w = getWidth() / d;
        c.translate(0, (getHeight() / d - 226) / 2);
        words(c, title, 0, 18, 18, Look.TEXT, true, Paint.Align.LEFT);
        scale(c, w, 50, without, before, loud, Look.SOFT);
        String top = limit == 100 ? getResources().getString(R.string.limit_none) : getResources().getString(R.string.limit_top, limit);
        scale(c, w, 146, with, after, top, Look.GOLD);
        c.restore();
    }

    private void scale(Canvas c, float w, float y, String name, int value, String about, int color) {
        words(c, name, 0, y + 30, 15, Look.SOFT, false, Paint.Align.LEFT);
        words(c, String.valueOf(value), w, y + 30, 34, color, true, Paint.Align.RIGHT);
        p.setColor(Look.RAIL);
        c.drawRoundRect(0, y + 42, w, y + 52, 5, 5, p);
        p.setColor(color);
        if (value > 0) c.drawRoundRect(0, y + 42, Math.max(10, w * value / 100), y + 52, 5, 5, p);
        words(c, about, 0, y + 72, 13, Look.SOFT, false, Paint.Align.LEFT);
    }

    private void words(Canvas c, String what, float x, float y, float size, int color, boolean strong, Paint.Align align) {
        p.setTypeface(strong ? Look.MEDIUM : Look.REGULAR);
        p.setTextAlign(align);
        p.setTextSize(size);
        p.setColor(color);
        c.drawText(what, x, y, p);
    }
}
