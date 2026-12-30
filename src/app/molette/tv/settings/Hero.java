// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;
import app.molette.tv.Look;

/** The left half of the settings: the speaker's volume, live, as a dial. */
final class Hero extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d = getResources().getDisplayMetrics().density;
    private int volume = -1;
    private float level;
    private boolean muted, seeking, late;

    Hero(Context c) { super(c); }

    void set(int volume, boolean muted) {
        if (volume == this.volume && muted == this.muted) return;
        this.volume = volume;
        this.muted = muted;
        invalidate();
    }

    /** Turns while the speaker is being looked for, slower once that takes long. */
    void seek(boolean seeking, boolean late) {
        if (seeking == this.seeking && late == this.late) return;
        this.seeking = seeking;
        this.late = late;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        int target = Math.max(0, volume);
        level += (target - level) * 0.2f;
        if (Math.abs(target - level) < 0.2f) level = target; else postInvalidateOnAnimation();
        float x = getWidth() / 2f, y = getHeight() / 2f, r = Math.min(x, y) - 6 * d;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(8 * d);
        paint.setColor(Look.RAIL);
        if (seeking) {
            c.drawCircle(x, y, r, paint);
            int turn = late ? 2600 : 1300;
            paint.setColor(late ? Look.SOFT : Look.GOLD);
            c.drawArc(x - r, y - r, x + r, y + r, SystemClock.uptimeMillis() % turn * 360f / turn, 79, false, paint);
            paint.setColor(Look.TEXT);
            paint.setStrokeWidth(3 * d);
            c.drawRoundRect(x - 26 * d, y - 9 * d, x + 26 * d, y + 9 * d, 9 * d, 9 * d, paint);
            paint.setStyle(Paint.Style.FILL);
            for (int i = -1; i < 2; i++) c.drawCircle(x + i * 14 * d, y, 2 * d, paint);
            postInvalidateOnAnimation();
            return;
        }
        c.drawArc(x - r, y - r, x + r, y + r, 135, 270, false, paint);
        if (volume > 0) {
            paint.setColor(muted ? Look.FAINT : Look.GOLD);
            c.drawArc(x - r, y - r, x + r, y + r, 135, Math.max(0.1f, 2.7f * level), false, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Look.LIGHT);
        paint.setTextSize(r * 0.68f);
        paint.setColor(volume < 0 || muted ? Look.SOFT : Look.TEXT);
        c.drawText(volume < 0 ? "–" : String.valueOf(volume), x, y - (paint.ascent() + paint.descent()) / 2, paint);
        paint.setColor(muted ? Look.WARM : Look.SOFT);
        Look.speaker(c, paint, x, y + r * 0.74f, r * 0.22f, target, muted);
    }
}
