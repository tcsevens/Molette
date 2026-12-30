// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;
import app.molette.tv.Look;
import app.molette.tv.R;

/** A short looping film, drawn here, of how to turn the service on: find it in the list, open it, switch it on, say OK. */
final class GuideView extends View {
    private static final int LENGTH_MS = 7000, W = 368, H = 207;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String app, title, other, use, ask;
    private final long start = SystemClock.uptimeMillis();
    int still = -1; // a moment to stay at, for tests

    GuideView(Context c) {
        super(c);
        app = c.getString(R.string.app_name);
        title = c.getString(R.string.access);
        other = c.getString(R.string.guide_other);
        ask = c.getString(R.string.guide_ask, app);
        use = c.getString(R.string.guide_use);
        setContentDescription(c.getString(R.string.access_go));
    }

    @Override protected void onDraw(Canvas c) {
        int now = still >= 0 ? still : (int) ((SystemClock.uptimeMillis() - start) % LENGTH_MS);
        c.save();
        c.scale(getWidth() / (float) W, getHeight() / (float) H);
        box(c, 0, 0, W, H, 14, Look.TRACK);
        box(c, 3, 3, W - 3, H - 3, 11, 0xFF1F1119);
        if (now < 2600) {
            words(c, title, 24, 34, 17, Look.TEXT);
            // The choice moves down to the app, which is then pressed.
            float at = ease((now - 700) / 500f) + ease((now - 1300) / 500f), press = now > 2200 ? 3 : 0;
            for (int i = 0; i < 3; i++) box(c, 20, 52 + i * 48, W - 20, 94 + i * 48, 10, 0xFF35232F);
            box(c, 20 + press, 52 + at * 48 + press / 2, W - 20 - press, 94 + at * 48 - press / 2, 10, Look.FOCUS);
            for (int i = 0; i < 3; i++) {
                int color = Math.abs(at - i) < 0.5f ? Look.ON_FOCUS : i == 2 ? Look.TEXT : Look.SOFT;
                words(c, i == 2 ? app : other, 36, 78 + i * 48, 15, color);
            }
        } else {
            float on = ease((now - 3500) / 300f);
            words(c, app, 24, 34, 17, Look.TEXT);
            box(c, 20, 52, W - 20, 94, 10, Look.FOCUS);
            words(c, use, 36, 78, 15, Look.ON_FOCUS);
            box(c, W - 78, 62, W - 36, 84, 11, on > 0.5f ? 0xFF2E9B63 : 0xFF8B8F98);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(W - 67 + 20 * on, 73, 8, p);
            if (now > 4100) {
                box(c, 20, 112, W - 20, 187, 12, 0xFF443040);
                words(c, ask, 36, 138, 14, Look.TEXT);
                boolean pressed = now > 5200;
                box(c, W - 106, 148, W - 34, 176, 9, pressed ? Look.GOOD : Look.FOCUS);
                words(c, pressed ? "OK ✓" : "OK", W - 84, 167, 14, Look.ON_FOCUS);
            }
        }
        // How far along it is.
        box(c, 20, H - 9, W - 20, H - 7, 1, 0xFF35232F);
        box(c, 20, H - 9, 20 + (W - 40) * now / (float) LENGTH_MS, H - 7, 1, Look.SOFT);
        c.restore();
        if (still < 0) postInvalidateOnAnimation();
    }

    private static float ease(float x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    private void box(Canvas c, float l, float t, float r, float b, float round, int color) {
        p.setColor(color);
        c.drawRoundRect(l, t, r, b, round, round, p);
    }

    private void words(Canvas c, String s, float x, float y, float size, int color) {
        p.setColor(color);
        p.setTypeface(Look.MEDIUM);
        p.setTextSize(size);
        c.drawText(s, x, y, p);
    }
}
