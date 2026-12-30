// SPDX-License-Identifier: MIT
package app.molette.tv.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import app.molette.tv.IconView;
import app.molette.tv.Look;
import app.molette.tv.R;

/** At the bottom of the screen, over a film: the two sound modes on one line, once OK was held. Everything is in dp. */
final class PanelView extends View {
    static final int HEIGHT = 52;
    private static final int[] NAMES = {R.string.night_name, R.string.voice_name}, ICONS = {IconView.MOON, IconView.VOICE};

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String[] names = new String[2];
    private final float[] wide = new float[2];
    private int[] modes = {-1, -1};
    private int at, busy = -1, refused = -1;

    PanelView(Context c) {
        super(c);
        font();
        for (int i = 0; i < 2; i++) {
            names[i] = c.getString(NAMES[i]);
            wide[i] = 44 + Math.max(p.measureText(names[i]), p.measureText(c.getString(R.string.refused_short))) + 38;
        }
    }

    int width() { return (int) Math.ceil(4 + wide[0] + 4 + wide[1] + 4); }

    void set(int[] modes, int at, int busy, int refused) {
        this.modes = modes;
        this.at = at;
        this.busy = busy;
        this.refused = refused;
        invalidate();
    }

    private void font() {
        p.setTypeface(Look.MEDIUM);
        p.setTextSize(17);
    }

    @Override protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density;
        c.save();
        c.scale(d, d);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xF2303846);
        c.drawRoundRect(0, 0, width(), HEIGHT, 26, 26, p);
        float x = 4;
        for (int i = 0; i < 2; i++) {
            boolean here = i == at, on = modes[i] == 1, has = modes[i] >= 0;
            if (here) {
                p.setColor(Look.WHITE);
                c.drawRoundRect(x, 4, x + wide[i], 48, 22, 22, p);
            }
            int ink = i == refused ? here ? 0xFF9A5B00 : Look.WARM : here ? 0xFF131417 : has ? Look.WHITE : 0x80F4F4F5;
            int green = here ? 0xFF1E7A4C : Look.ON_TEXT;
            IconView.draw(c, p, ICONS[i], x + 24, 26, 20, on && i != refused ? green : ink);
            font();
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.LEFT);
            p.setColor(ink);
            c.drawText(i == refused ? getContext().getString(R.string.refused_short) : names[i], x + 44, 32, p);
            // Full when on, empty when off, half-size while the speaker is asked.
            if (has) {
                float dot = x + wide[i] - 21;
                if (i == busy) {
                    p.setColor(ink);
                    c.drawCircle(dot, 26, 2.5f, p);
                } else if (on) {
                    p.setColor(here ? 0xFF2E9E62 : Look.ON_TEXT);
                    c.drawCircle(dot, 26, 5, p);
                } else {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(1.5f);
                    p.setColor(here ? 0xFF6E727B : 0xFFAEB5C0);
                    c.drawCircle(dot, 26, 4.25f, p);
                    p.setStyle(Paint.Style.FILL);
                }
            }
            x += wide[i] + 4;
        }
        c.restore();
    }
}
