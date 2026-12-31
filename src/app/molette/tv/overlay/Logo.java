// SPDX-License-Identifier: MIT
package app.molette.tv.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import app.molette.tv.Look;
import app.molette.tv.R;
import app.molette.tv.speaker.Format;

/** Draws a sound format: its maker's logo, or its name if there isn't one. Everything is in dp. */
final class Logo {
    private static final int GAP = 12;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final boolean atmos;
    private final Drawable whole, maker; // the logo of Dolby Atmos, and the one of Dolby or DTS. Null without.
    private final float makerHeight;
    private final String name; // what the logo doesn't say
    private final String above, below; // the same in two short lines

    Logo(Context c, Format f) {
        atmos = f.isAtmos();
        whole = atmos ? logo(c, R.drawable.logo_atmos) : null;
        maker = f.maker == Format.DOLBY ? logo(c, R.drawable.logo_dolby) : f.maker == Format.DTS ? logo(c, R.drawable.logo_dts) : null;
        makerHeight = f.maker == Format.DTS ? 0.9f : 1;
        String stereo = c.getString(R.string.stereo);
        name = f.isStereo() ? stereo : (f.codec + " " + f.channels).trim();
        above = maker != null || f.isStereo() || f.channels.isEmpty() ? "" : f.codec;
        below = f.isStereo() ? stereo : f.channels.isEmpty() ? f.codec : f.channels;
        p.setTypeface(Look.MEDIUM);
        p.setColor(Look.WHITE);
    }

    private static Drawable logo(Context c, int id) {
        Drawable d = c.getDrawable(id).mutate();
        d.setTint(Look.WHITE);
        return d;
    }

    private static float wide(Drawable d, float height) { return height * d.getIntrinsicWidth() / d.getIntrinsicHeight(); }

    // On one line, for a notification

    float width() {
        if (atmos) return wide(whole, 34);
        p.setTextSize(20);
        float words = p.measureText(name);
        if (maker == null) return words;
        return wide(maker, 22 * makerHeight) + (words == 0 ? 0 : GAP + words);
    }

    /** From this left edge, and centered on this height. */
    void line(Canvas c, float x, float y) {
        if (atmos) {
            draw(c, whole, x, y, 34);
            return;
        }
        if (maker != null) {
            draw(c, maker, x, y, 22 * makerHeight);
            x += wide(maker, 22 * makerHeight) + GAP;
        }
        p.setTextAlign(Paint.Align.LEFT);
        words(c, name, x, y, 20);
    }

    // On one short line, for the small label in the bar

    float shortWidth() {
        p.setTextSize(12);
        return p.measureText(shortName()) + (maker == null ? 0 : wide(maker, 11 * makerHeight) + 5);
    }

    /** Around this point. */
    void shortLine(Canvas c, float x, float y) {
        x -= shortWidth() / 2;
        if (maker != null) {
            draw(c, maker, x, y, 11 * makerHeight);
            x += wide(maker, 11 * makerHeight) + 5;
        }
        p.setTextAlign(Paint.Align.LEFT);
        words(c, shortName(), x, y, 12);
    }

    private String shortName() { return (above + " " + below).trim(); }

    // Two short lines, for the bar

    /** Around this point, at most 48 wide and 40 tall. A tiny picture only has room for one of them. */
    void stack(Canvas c, float x, float y, boolean tiny) {
        float size = tiny ? 21 : 13;
        p.setTextAlign(Paint.Align.CENTER);
        if (tiny) {
            if (maker != null) middle(c, x, y, 26 * makerHeight); else fit(c, below, x, y, size);
        } else if (maker == null && above.isEmpty()) fit(c, below, x, y, size);
        else if (below.isEmpty()) middle(c, x, y, 16 * makerHeight);
        else {
            if (maker != null) middle(c, x, y - 8, 16 * makerHeight); else fit(c, above, x, y - 9, size);
            fit(c, below, x, y + 11, size);
        }
    }

    private void middle(Canvas c, float x, float y, float height) { draw(c, maker, x - wide(maker, height) / 2, y, height); }

    private void fit(Canvas c, String words, float x, float y, float size) {
        p.setTextSize(size);
        words(c, words, x, y, Math.min(size, size * 48 / p.measureText(words)));
    }

    private void words(Canvas c, String words, float x, float y, float size) {
        p.setTextSize(size);
        c.drawText(words, x, y - (p.ascent() + p.descent()) / 2, p);
    }

    /** A drawable only takes whole numbers, so it's made large and drawn smaller. */
    private static void draw(Canvas c, Drawable d, float x, float y, float height) {
        int tall = 200;
        c.save();
        c.translate(x, y - height / 2);
        c.scale(height / tall, height / tall);
        d.setBounds(0, 0, Math.round(wide(d, tall)), tall);
        d.draw(c);
        c.restore();
    }
}
