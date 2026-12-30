// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import app.molette.tv.Look;

/** The settings' background: plum, with a coral light at the top left and a violet one at the bottom right. */
public final class Glow extends Drawable {
    private final Paint coral = new Paint(Paint.DITHER_FLAG), violet = new Paint(Paint.DITHER_FLAG);

    @Override protected void onBoundsChange(Rect b) {
        light(coral, 0x80FF6650, b.width() * 0.04f, 0, b.width() * 0.65f, b.height() * 0.85f);
        light(violet, 0x8C873DDC, b.width(), b.height() * 1.04f, b.width() * 0.75f, b.height() * 0.96f);
    }

    private static void light(Paint p, int color, float x, float y, float wide, float high) {
        if (wide <= 0 || high <= 0) return;
        Shader s = new RadialGradient(0, 0, 1, color, color & 0xFFFFFF, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        m.setScale(wide, high);
        m.postTranslate(x, y);
        s.setLocalMatrix(m);
        p.setShader(s);
    }

    @Override public void draw(Canvas c) {
        c.drawColor(Look.BACK);
        c.drawRect(getBounds(), coral);
        c.drawRect(getBounds(), violet);
    }

    @Override public void setAlpha(int alpha) {}

    @Override public void setColorFilter(ColorFilter filter) {}

    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
