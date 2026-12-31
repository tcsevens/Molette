// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.KeyEvent;
import android.view.View;
import app.molette.tv.Look;
import app.molette.tv.R;
import app.molette.tv.overlay.Bar;
import app.molette.tv.overlay.Spot;

/** A small TV, on which the arrows move the bar, or the notification for the sound format. */
final class ScreenView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d = getResources().getDisplayMetrics().density;
    private final Spot spot;
    private final Runnable moved, done;
    private float x = -1, y;

    ScreenView(Context c, Spot spot, Runnable moved, Runnable done) {
        super(c);
        this.spot = spot;
        this.moved = moved;
        this.done = done;
        setFocusable(true);
        setContentDescription(c.getString(R.string.position));
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT: return go(-1, 0);
            case KeyEvent.KEYCODE_DPAD_RIGHT: return go(1, 0);
            case KeyEvent.KEYCODE_DPAD_UP: return go(0, -1);
            case KeyEvent.KEYCODE_DPAD_DOWN: return go(0, 1);
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                if (e.getRepeatCount() == 0) e.startTracking();
                return true;
            default: return super.onKeyDown(code, e);
        }
    }

    // On release, so that the row that opens this page doesn't get the end of the press.
    @Override public boolean onKeyUp(int code, KeyEvent e) {
        if (code != KeyEvent.KEYCODE_DPAD_CENTER && code != KeyEvent.KEYCODE_ENTER) return super.onKeyUp(code, e);
        if (e.isTracking()) done.run();
        return true;
    }

    private boolean go(int columns, int rows) {
        if (spot.move(getContext(), columns, rows)) {
            invalidate();
            moved.run();
        }
        return true;
    }

    /** Tall ones are drawn shorter than they are, so they have to be slimmer too. */
    private static int bigger(int style) { return Bar.height(style) > 150 ? 24 : 400; }

    /** How wide the visible part is. */
    private static int slim(int style) {
        return style == Bar.PINK || style == Bar.WHITE || style == Bar.FOLLOW ? 16 : Bar.width(style);
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), edge = 1.5f * d, pad = 18 * d, scale = 0.5f;
        int style = Bar.style(getContext());
        boolean along = style == Bar.EDGE;
        float bw = along ? 6 * d : Math.max(8 * d, Math.min(bigger(style), slim(style)) * scale * d);
        float bh = Math.min(h * 0.28f, Bar.height(style) * scale * d);
        if (spot == Spot.FORMAT) {
            bw = 48 * d;
            bh = 18 * d;
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Look.CARD);
        c.drawRoundRect(edge, edge, w - edge, h - edge, 14 * d, 14 * d, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2 * edge);
        paint.setColor(isFocused() ? Look.FOCUS : Look.TRACK);
        c.drawRoundRect(edge, edge, w - edge, h - edge, 14 * d, 14 * d, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Look.TRACK);
        for (int i = 0; i < 9; i++) {
            c.drawCircle(pad + bw / 2 + (i % 3) * (w - 2 * pad - bw) / 2, pad + bh / 2 + (i / 3) * (h - 2 * pad - bh) / 2, 2.5f * d, paint);
        }
        float toX = pad + spot.column(getContext()) * (w - 2 * pad - bw) / 2, toY = pad + spot.row(getContext()) * (h - 2 * pad - bh) / 2;
        if (x < 0) { x = toX; y = toY; }
        x += (toX - x) * 0.35f;
        y += (toY - y) * 0.35f;
        if (Math.abs(toX - x) + Math.abs(toY - y) < 0.5f) { x = toX; y = toY; } else postInvalidateOnAnimation();
        paint.setColor(Look.TEXT);
        float round = Math.min(bw, bh) / 2;
        c.drawRoundRect(x, y, x + bw, y + bh, round, round, paint);
    }
}
