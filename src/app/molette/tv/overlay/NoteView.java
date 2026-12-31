// SPDX-License-Identifier: MIT
package app.molette.tv.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import app.molette.tv.Prefs;
import app.molette.tv.speaker.Format;

/** Over a film: the sound just changed to this format. It fills the height it's given. */
public final class NoteView extends View {
    static final int HEIGHT = 56; // in dp
    private static final int SIDE = 22;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Logo logo;

    public NoteView(Context c, Format format) {
        super(c);
        logo = new Logo(c, format);
        setContentDescription(format.toString());
    }

    /** In percent. */
    public static int clear(Context c) { return Prefs.of(c).getInt(Prefs.FORMAT_CLEAR, 20); }

    /** How wide it is at this height, in the same unit. */
    public int width(int height) { return (int) Math.ceil((logo.width() + 2 * SIDE) * height / HEIGHT); }

    @Override protected void onDraw(Canvas c) {
        float scale = getHeight() / (float) HEIGHT;
        c.save();
        c.scale(scale, scale);
        p.setColor((255 * (100 - clear(getContext())) / 100) << 24 | 0x131417);
        c.drawRoundRect(0, 0, getWidth() / scale, HEIGHT, HEIGHT / 2f, HEIGHT / 2f, p);
        logo.line(c, SIDE, HEIGHT / 2f);
        c.restore();
    }
}
