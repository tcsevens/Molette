// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import app.molette.tv.Buttons;
import app.molette.tv.Look;
import app.molette.tv.R;

/** A remote, with a colored button for everything that has been given one. Everything is in dp. */
final class RemoteView extends View {
    static final int WIDTH = 330, HEIGHT = 440;
    private static final int[] COLORS = {Look.ON_TEXT, Look.WARM, 0xFFB79CF5, 0xFF7DB8F7};

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    RemoteView(Context c) { super(c); }

    @Override protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density;
        c.save();
        c.scale(d, d);
        c.translate(WIDTH / 2f, 0);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF35232F);
        c.drawRoundRect(-60, 0, 60, 372, 38, 38, p);
        p.setColor(0xFF543F4D);
        c.drawCircle(-29, 32, 10, p);
        c.drawCircle(29, 32, 10, p);
        c.drawCircle(0, 96, 40, p);
        p.setColor(0xFF35232F);
        c.drawCircle(0, 96, 16, p);
        p.setColor(Look.TEXT);
        c.drawRoundRect(-18, 156, 18, 242, 18, 18, p);
        p.setColor(Look.ON_FOCUS);
        c.drawRect(-7, 173.5f, 7, 176.5f, p);
        c.drawRect(-1.5f, 168, 1.5f, 182, p);
        c.drawRect(-7, 221.5f, 7, 224.5f, p);
        p.setTypeface(Look.REGULAR);
        p.setTextSize(14);
        p.setTextAlign(Paint.Align.LEFT);
        int[] names = {R.string.mute, R.string.tv, R.string.night_short, R.string.voice_short};
        float wide = 0;
        boolean[] has = new boolean[4];
        for (int i = 0; i < 4; i++) {
            has[i] = Buttons.isChosen(getContext(), i) && !Page.lacks(Buttons.mode(i));
            p.setColor(has[i] ? COLORS[i] : 0xFF543F4D);
            c.drawCircle(i % 2 == 0 ? -29 : 29, i < 2 ? 278 : 324, 14, p);
            if (has[i]) wide += 17 + p.measureText(getContext().getString(names[i])) + 18;
        }
        float x = -(wide - 18) / 2;
        for (int i = 0; i < 4; i++) {
            if (!has[i]) continue;
            String name = getContext().getString(names[i]);
            p.setColor(COLORS[i]);
            c.drawCircle(x + 5, 405, 5, p);
            p.setColor(Look.SOFT);
            c.drawText(name, x + 17, 410, p);
            x += 17 + p.measureText(name) + 18;
        }
        c.restore();
    }
}
