// SPDX-License-Identifier: MIT
package app.molette.tv.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;
import app.molette.tv.speaker.Format;

/** Shows a bar, at its real size or shrunk to fit, with a level that glides. */
public final class VolumeView extends View {
    private final Bar bar = new Bar();
    private final float d = getResources().getDisplayMetrics().density;
    private final boolean shrink;
    private boolean known;

    /** Format is the one to draw the logo of, or null without. */
    public VolumeView(Context c, int style, boolean number, boolean left, boolean shrink, boolean ring, Format format) {
        super(c);
        bar.style = style;
        bar.number = number;
        bar.left = left;
        this.shrink = shrink;
        if (ring) bar.ring = new Ring();
        if (format != null) format(format);
        bar.thick = shrink ? 2.2f : 1;
    }

    public void set(int volume, boolean muted) {
        volume = Math.max(0, Math.min(100, volume));
        if (known && volume != bar.volume) bar.direction = volume > bar.volume ? 1 : -1;
        bar.volume = volume;
        bar.muted = muted;
        if (!known) bar.level = volume;
        known = true;
        invalidate();
    }

    /** The round for the sound modes, or null. */
    public Ring ring() { return bar.ring; }

    boolean hasLogo() { return bar.logo != null; }

    void format(Format format) {
        bar.logo = new Logo(getContext(), format);
        invalidate();
    }

    /** For a press that changes nothing, such as up at 100. */
    void pressed(int direction) { bar.direction = direction; }

    @Override protected void onDraw(Canvas c) {
        bar.level += (bar.volume - bar.level) * 0.3f;
        if (Math.abs(bar.volume - bar.level) < 0.2f) bar.level = bar.volume; else postInvalidateOnAnimation();
        c.save();
        boolean ring = bar.ring != null, logo = bar.logo != null, moving;
        float w = Bar.width(bar.style, ring, logo), h = Bar.height(bar.style, ring, logo);
        if (shrink) {
            float scale = Math.min(getWidth() / w, getHeight() / h);
            c.translate((getWidth() - w * scale) / 2, (getHeight() - h * scale) / 2);
            c.scale(scale, scale);
            moving = bar.draw(c, w, h);
        } else {
            c.scale(d, d);
            moving = bar.draw(c, getWidth() / d, getHeight() / d);
        }
        c.restore();
        if (moving) postInvalidateOnAnimation();
    }
}
