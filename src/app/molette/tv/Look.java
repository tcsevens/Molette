// SPDX-License-Identifier: MIT
package app.molette.tv;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;

/** Colors and shapes shared by the bar and the settings. */
public final class Look {
    public static final int BACK = 0xFF21131F, CARD = 0x9E160C14, RAIL = 0x24FFFFFF, TRACK = 0xFF3A3D44;
    public static final int TEXT = 0xFFF8F0E6, SOFT = 0xFFD9CBCB, FAINT = 0xFF9A8790;
    public static final int FOCUS = 0xFFF8F0E6, ON_FOCUS = 0xFF1F1119, ON_FOCUS_SOFT = 0xFF66525A;
    public static final int WHITE = 0xFFF4F4F5; // over a film
    public static final int GOOD = 0xFF8FE5B4, GOLD = 0xFFF2C66D, WARM = 0xFFFFB95E, ON = 0xFF1F4431, ON_TEXT = 0xFF8FE5B4;
    public static final Typeface REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    public static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    public static final Typeface LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);

    private Look() {}

    /** A speaker with none, one or two waves, or a cross, centered on x and y. */
    public static void speaker(Canvas c, Paint p, float x, float y, float size, int volume, boolean muted) {
        float u = size / 24;
        p.setStyle(Paint.Style.FILL);
        Path body = new Path();
        body.moveTo(x - 9 * u, y - 3 * u);
        body.lineTo(x - 5 * u, y - 3 * u);
        body.lineTo(x, y - 7.5f * u);
        body.lineTo(x, y + 7.5f * u);
        body.lineTo(x - 5 * u, y + 3 * u);
        body.lineTo(x - 9 * u, y + 3 * u);
        body.close();
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(1.8f * u);
        p.setStyle(Paint.Style.FILL_AND_STROKE);
        c.drawPath(body, p);
        p.setStyle(Paint.Style.STROKE);
        if (muted) {
            c.drawLine(x + 4.5f * u, y - 3 * u, x + 10.5f * u, y + 3 * u, p);
            c.drawLine(x + 10.5f * u, y - 3 * u, x + 4.5f * u, y + 3 * u, p);
        } else {
            if (volume > 0) c.drawArc(x - 4 * u, y - 4 * u, x + 4 * u, y + 4 * u, -40, 80, false, p);
            if (volume > 40) c.drawArc(x - 8 * u, y - 8 * u, x + 8 * u, y + 8 * u, -45, 90, false, p);
        }
        p.setStyle(Paint.Style.FILL);
    }
}
