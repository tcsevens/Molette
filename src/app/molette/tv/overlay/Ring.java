// SPDX-License-Identifier: MIT
package app.molette.tv.overlay;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import app.molette.tv.Look;

/**
 * The small round for the sound modes: a moon and a person, each green while its mode is on,
 * in a ring that fills while OK is held.
 */
public final class Ring {
    private static final int PULSE_MS = 500, REST = 0xFF6C7687;
    private static final Path MOON = new Path(), SHOULDERS = new Path();

    static {
        Path bite = new Path();
        MOON.addCircle(9.36f, 9.39f, 8.2f, Path.Direction.CW);
        bite.addCircle(14.26f, 5.19f, 6.6f, Path.Direction.CW);
        MOON.op(bite, Path.Op.DIFFERENCE);
        SHOULDERS.moveTo(0.8f, 14.2f);
        SHOULDERS.rCubicTo(0, -3.2f, 2.2f, -5, 5.2f, -5);
        SHOULDERS.rCubicTo(3, 0, 5.2f, 1.8f, 5.2f, 5);
        SHOULDERS.close();
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] modes = new int[2];
    private long heldAt, pulsedAt;
    private int pulsed = -1;
    private boolean refused, loop;
    int clear; // how see-through all but the two icons is, in percent

    public void set(int[] now) {
        modes[0] = now[0];
        modes[1] = now[1];
    }

    /** Starts to fill, or empties. */
    void hold(boolean on) { heldAt = on ? SystemClock.uptimeMillis() : 0; }

    /** Fills over and over, to show how it works. */
    public void loop() {
        loop = true;
        hold(true);
    }

    /** Points out the mode that just changed, or that the speaker refused. */
    void pulse(int mode, boolean refused) {
        pulsed = mode;
        pulsedAt = SystemClock.uptimeMillis();
        this.refused = refused;
    }

    /** Draws it that wide, and returns whether it's still moving. */
    boolean draw(Canvas c, float x, float y, float size) {
        long now = SystemClock.uptimeMillis();
        float part = heldAt == 0 ? 0 : (now - heldAt) / (float) Overlay.HOLD_OK_MS;
        if (loop) part = part % 3.2f; // then a pause
        boolean moving = loop || heldAt != 0 && part < 1;
        int rest = (255 * (100 - clear) / 100) << 24 | REST & 0xFFFFFF;
        c.save();
        c.translate(x - size / 2, y - size / 2);
        c.scale(size / 36, size / 36);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStrokeWidth(2.6f);
        p.setColor(refused ? Look.WARM : rest);
        c.drawCircle(18, 18, 16.2f, p);
        p.setColor(Look.ON_TEXT);
        if (part > 0) c.drawArc(1.8f, 1.8f, 34.2f, 34.2f, -90, 360 * Math.min(1, part), false, p);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(1.3f);
        p.setColor(rest);
        c.drawLine(23.2f, 9.2f, 12.8f, 26.8f, p);
        if (clear > 0) p.setShadowLayer(2.5f, 0, 0.8f, 0xD0000000); // to stand out from the film
        for (int i = 0; i < 2; i++) {
            float t = i == pulsed ? (now - pulsedAt) / (float) PULSE_MS : 1;
            moving |= t < 1;
            float big = t < 1 ? 1 + 0.35f * (float) Math.sin(Math.PI * t) : 1;
            c.save();
            c.scale(big, big, i == 0 ? 11.8f : 23.7f, i == 0 ? 13 : 21.5f);
            c.translate(i == 0 ? 6.6f : 19.4f, i == 0 ? 7.2f : 15.6f);
            p.setColor(refused && i == pulsed ? Look.WARM : modes[i] == 1 ? Look.ON_TEXT : Look.WHITE);
            if (i == 0) {
                c.scale(0.62f, 0.62f);
                p.setStyle(Paint.Style.FILL);
                c.drawPath(MOON, p);
            } else {
                c.scale(0.72f, 0.72f);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setStrokeWidth(1.9f);
                c.drawCircle(6, 4, 3, p);
                c.drawPath(SHOULDERS, p);
            }
            c.restore();
        }
        p.clearShadowLayer();
        c.restore();
        return moving;
    }
}
