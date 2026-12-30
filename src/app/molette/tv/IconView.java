// SPDX-License-Identifier: MIT
package app.molette.tv;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** A line icon that takes the color for the state of the button it's in. */
public final class IconView extends View {
    public static final int SPEAKER = 0, SCREEN = 1, REMOTE = 2, HEART = 3, MOON = 4, VOICE = 5, CHECK = 6, WARN = 7;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int which;
    private final ColorStateList colors;

    public IconView(Context c, int which, ColorStateList colors) {
        super(c);
        this.which = which;
        this.colors = colors;
    }

    @Override protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        int color = colors.getColorForState(getDrawableState(), colors.getDefaultColor());
        draw(c, p, which, getWidth() / 2f, getHeight() / 2f, Math.min(getWidth(), getHeight()), color);
    }

    public static void draw(Canvas c, Paint p, int which, float x, float y, float size, int color) {
        c.save();
        c.translate(x - size / 2, y - size / 2);
        c.scale(size / 24, size / 24);
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.8f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        Path t = new Path();
        switch (which) {
            case SPEAKER:
                c.drawRoundRect(2.5f, 9, 21.5f, 15.5f, 3.2f, 3.2f, p);
                for (int i = 7; i < 18; i += 5) c.drawPoint(i, 12.25f, p);
                break;
            case SCREEN:
                c.drawRoundRect(3, 4.5f, 21, 16.5f, 2.2f, 2.2f, p);
                c.drawLine(9, 20, 15, 20, p);
                c.drawLine(16.5f, 8, 16.5f, 13, p);
                break;
            case REMOTE:
                c.drawRoundRect(7.5f, 2.5f, 16.5f, 21.5f, 3.4f, 3.4f, p);
                c.drawCircle(12, 7.5f, 1.8f, p);
                c.drawLine(12, 13, 12, 17, p);
                break;
            case HEART:
                t.moveTo(12, 19.5f);
                t.cubicTo(12, 19.5f, 4, 14.8f, 4, 9.3f);
                t.cubicTo(4, 4.6f, 10, 3.6f, 12, 7.4f);
                t.cubicTo(14, 3.6f, 20, 4.6f, 20, 9.3f);
                t.cubicTo(20, 14.8f, 12, 19.5f, 12, 19.5f);
                break;
            case MOON:
                t.moveTo(19.5f, 14.2f);
                t.cubicTo(13, 16.5f, 7.5f, 11, 9.8f, 4.5f);
                t.cubicTo(1.5f, 7.5f, 2.5f, 20, 12.2f, 20);
                t.cubicTo(15.5f, 20, 18.5f, 17.8f, 19.5f, 14.2f);
                break;
            case VOICE:
                c.drawCircle(12, 8, 3.7f, p);
                t.moveTo(5.5f, 19.5f);
                t.cubicTo(5.5f, 12.8f, 18.5f, 12.8f, 18.5f, 19.5f);
                t.close();
                break;
            case CHECK:
                t.moveTo(5.5f, 12.5f);
                t.lineTo(9.5f, 16.5f);
                t.lineTo(18.5f, 7);
                break;
            default:
                t.moveTo(12, 4);
                t.lineTo(21.2f, 19.5f);
                t.lineTo(2.8f, 19.5f);
                t.close();
                c.drawLine(12, 10, 12, 14.2f, p);
                c.drawPoint(12, 16.9f, p);
        }
        c.drawPath(t, p);
        p.setStyle(Paint.Style.FILL);
        c.restore();
    }
}
