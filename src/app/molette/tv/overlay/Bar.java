// SPDX-License-Identifier: MIT
package app.molette.tv.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import app.molette.tv.Look;
import app.molette.tv.Prefs;

/** The ten looks of the volume bar. Everything is in dp. */
public final class Bar {
    public static final int PILL = 0, COLUMN = 1, DIAL = 2, PINK = 3, WHITE = 4, SLIDER = 5, BUTTONS = 6, FOLLOW = 7, EDGE = 8, CAPSULE = 9;
    private static final int[] WIDTHS = {288, 60, 116, 64, 64, 56, 104, 120, 140, 64};
    private static final int[] HEIGHTS = {52, 260, 116, 316, 316, 326, 164, 330, 320, 164};
    private static final int SLIDER_LOGO = 50, LOGO = 52, PILL_LOGO = 56, BUTTONS_LOGO = 40, CAPSULE_LOGO = 56; // what the logo adds
    private static final int INK = 0xF0131417;

    // What to draw.
    int style;
    boolean number, left, muted;
    Ring ring; // for the sound modes, or null
    Logo logo; // of the sound format, or null
    int volume, direction = 1;
    float level, thick = 1; // small pictures need thicker lines

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    public static int style(Context c) { return Math.max(0, Math.min(WIDTHS.length - 1, Prefs.of(c).getInt(Prefs.STYLE, SLIDER))); }

    public static boolean number(Context c) { return Prefs.isOn(c, Prefs.NUMBER); }

    /** Whether the logo of the sound format goes in the bar. The plus and minus have a setting of their own. */
    public static boolean logo(Context c) {
        return Prefs.isOn(c, Prefs.FORMAT_IN_BAR) && (style(c) != BUTTONS || Prefs.isOn(c, Prefs.FORMAT_IN_PLUS));
    }

    public static int width(int style) { return WIDTHS[style]; }

    /** With the ring and the logo, which make most of them longer. */
    public static int width(int style, boolean ring, boolean logo) {
        return WIDTHS[style] + (style != PILL ? 0 : (ring ? 44 : 0) + (logo ? PILL_LOGO : 0));
    }

    public static int height(int style, boolean ring, boolean logo) {
        if (style == PILL || style == EDGE) return HEIGHTS[style];
        int more = ring ? style == SLIDER ? 40 : style == BUTTONS || style == CAPSULE ? 58 : 56 : 0;
        if (logo) more += style == CAPSULE ? CAPSULE_LOGO : above(style);
        return HEIGHTS[style] + more;
    }

    /** How much room the logo takes above the bar. */
    private static int above(int style) {
        switch (style) {
            case PILL: case EDGE: case CAPSULE: return 0;
            case BUTTONS: return BUTTONS_LOGO;
            case SLIDER: return SLIDER_LOGO;
            case FOLLOW: return LOGO - 6; // it's tall, and the panel has to fit under it
            default: return LOGO;
        }
    }

    /** The edge one is this tall in small pictures only: on the screen it's as tall as the screen. */
    public static int height(int style) { return HEIGHTS[style]; }

    /** Returns whether it's still moving. */
    boolean draw(Canvas c, float w, float h) {
        if (logo != null) c.translate(0, above(style));
        bar(c, w, style == EDGE || style == CAPSULE ? h : HEIGHTS[style]);
        if (logo != null) logo(c, w, h);
        if (ring == null) return false;
        switch (style) {
            case PILL: return ring.draw(c, 305, 26, 36);
            case SLIDER: return ring.draw(c, 28, 340, 36);
            case COLUMN: return round(c, 30, 294);
            case DIAL: return round(c, 58, 150);
            case BUTTONS: return round(c, 52, 200);
            case CAPSULE: return round(c, 32, h - 34);
            case FOLLOW: return round(c, left ? 22 : 98, 364);
            case EDGE: return round(c, left ? 44 : w - 44, h - 104);
            default: return round(c, 32, 350);
        }
    }

    private boolean round(Canvas c, float x, float y) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(INK);
        c.drawCircle(x, y, 22, p);
        return ring.draw(c, x, y, 34);
    }

    /** In the bar if it's a box, or in a box of its own above it. The plus is one too: it's long enough for both. */
    private void logo(Canvas c, float w, float h) {
        boolean tiny = thick > 1;
        if (style == PILL) {
            logo.stack(c, (ring == null ? 288 : 332) + 20, 26, tiny);
            return;
        }
        if (style == SLIDER) {
            logo.stack(c, 28, (number ? 0 : 32) - 20, tiny);
            return;
        }
        if (style == BUTTONS) {
            logo.color(direction > 0 && !muted ? 0xFF131417 : Look.WHITE);
            logo.stack(c, 52, -11, tiny);
            return;
        }
        if (style == CAPSULE) {
            logo.stack(c, 32, 191, tiny);
            return;
        }
        float x = 32, y = -30;
        switch (style) {
            case COLUMN: x = 30; if (!number) y += 52; break;
            case DIAL: x = 58; break;
            case FOLLOW: x = left ? 26 : 94; y += 6; break;
            case EDGE:
                if (tiny) return; // no room
                x = left ? 44 : w - 44;
                y = h - (ring == null ? 104 : 160);
                break;
            default: if (!number) y += 34;
        }
        p.setStyle(Paint.Style.FILL);
        box(c, x - 26, y - 22, x + 26, y + 22, 16, INK);
        logo.stack(c, x, y, tiny);
    }

    private void bar(Canvas c, float w, float h) {
        int ink = muted ? 0xFF8B8F98 : Look.WHITE, icon = muted ? Look.WARM : Look.WHITE;
        p.setStyle(Paint.Style.FILL);
        float part = level / 100;
        switch (style) {
            case PILL: {
                float end = number ? 228 : 262;
                box(c, 0, 0, w, h, 26, INK);
                speaker(c, 29, 26, 22, icon);
                box(c, 52, 23, end, 29, 3, Look.TRACK);
                if (level > 0) box(c, 52, 23, Math.max(58, 52 + (end - 52) * part), 29, 3, ink);
                if (number) digits(c, 255, 26, 20, ink, false);
                break;
            }
            case COLUMN:
                if (number) {
                    box(c, 2, 0, 58, 40, 14, INK);
                    digits(c, 30, 20, 24, ink, false);
                }
                box(c, 0, 52, 60, 260, 22, INK);
                fill(c, 0, 52, 60, 260, 22, part, ink);
                p.setColor(0xFF131417);
                c.drawCircle(30, 230, 19, p);
                speaker(c, 30, 230, 22, icon);
                break;
            case DIAL:
                p.setColor(INK);
                c.drawCircle(58, 58, 58, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(6);
                p.setColor(Look.TRACK);
                c.drawArc(11, 11, 105, 105, 135, 270, false, p);
                p.setColor(ink);
                if (level > 0) c.drawArc(11, 11, 105, 105, 135, 270 * part, false, p);
                p.setStyle(Paint.Style.FILL);
                if (number) {
                    digits(c, 58, 55, 36, ink, false);
                    speaker(c, 58, 95, 18, icon);
                } else speaker(c, 58, 58, 40, icon);
                break;
            case PINK: case WHITE:
                if (number) digits(c, 32, 16, 24 * Math.min(2, thick), Look.WHITE, true);
                box(c, 31 - 4 * thick, 39, 33 + 4 * thick, 281, 1 + 4 * thick, 0x40000000);
                box(c, 32 - 4 * thick, 40, 32 + 4 * thick, 280, 4 * thick, style == PINK ? 0xFF8E8A90 : 0xB826262A);
                fill(c, 32 - 4 * thick, 40, 32 + 4 * thick, 280, 4 * thick, part, style == PINK && !muted ? 0xFFE0115F : ink);
                if (style == PINK) {
                    p.setColor(0xFFFFFFFF);
                    c.drawCircle(32, 40 + 4 * thick, 3 * thick, p);
                    c.drawCircle(32, 280 - 4 * thick, 3 * thick, p);
                }
                if (muted) {
                    p.setColor(INK);
                    c.drawCircle(32, 301, 15, p);
                    speaker(c, 31, 301, 18, icon);
                }
                break;
            case SLIDER: {
                box(c, 0, (number ? 0 : 32) - (logo == null ? 0 : SLIDER_LOGO), 56, ring == null ? 326 : 366, 28, 0xF2303846);
                if (number) digits(c, 28, 28, thick > 1 ? 34 : 20, Look.WHITE, false);
                float at = 274 - 220 * part;
                box(c, 28 - 2 * thick, 54, 28 + 2 * thick, 274, 2 * thick, 0xFF6C7687);
                box(c, 28 - 2 * thick, at, 28 + 2 * thick, 274, 2 * thick, ink);
                p.setColor(ink);
                c.drawCircle(28, at, thick > 1 ? 17 : 11, p);
                speaker(c, 28, 302, 22, icon);
                break;
            }
            case BUTTONS:
                button(c, 52, 24, logo == null ? 0 : BUTTONS_LOGO, true, direction > 0 && !muted);
                button(c, 52, 140, 0, false, direction < 0 && !muted);
                shadow(true);
                if (number) {
                    p.setTypeface(Look.MEDIUM);
                    p.setFontFeatureSettings("tnum");
                    p.setTextSize(30);
                    float words = p.measureText(String.valueOf(volume)), from = 52 - (30 + words) / 2;
                    speaker(c, from + 11, 82, 26, icon);
                    digits(c, from + 30 + words / 2, 82, 30, ink, true);
                } else speaker(c, 52, 82, 32, icon);
                shadow(false);
                break;
            case CAPSULE: capsule(c, h, ink); break;
            case FOLLOW: {
                float x = left ? 0 : 120 - 10 * thick, at = 310 - 290 * part;
                box(c, x, 20, x + 10 * thick, 310, 5 * thick, 0xB3131417);
                fill(c, x, 20, x + 10 * thick, 310, 5 * thick, part, ink);
                if (!number && !muted) break;
                if (thick > 1) {
                    box(c, 0, at - 32, 88, at + 32, 20, Look.WHITE);
                    digits(c, 44, at, 42, 0xFF131417, false);
                    break;
                }
                float from = left ? 22 : 38;
                box(c, from, at - 20, from + 60, at + 20, 14, muted ? INK : Look.WHITE);
                if (muted) speaker(c, from + 29, at, 24, icon); else digits(c, from + 30, at, 22, 0xFF131417, false);
                break;
            }
            default: {
                float wide = 6 * thick, x = left ? 0 : w - wide;
                p.setColor(0x99131417);
                c.drawRect(x, 0, x + wide, h, p);
                p.setColor(ink);
                c.drawRect(x, h - h * part, x + wide, h, p);
                if (thick > 1) {
                    if (number) digits(c, 78, h - 40, 62, Look.WHITE, true);
                    break;
                }
                shadow(true);
                float near = left ? 44 : number ? w - 108 : w - 44;
                speaker(c, near, h - 49, 26, icon);
                shadow(false);
                if (number) digits(c, left ? 92 : w - 54, h - 49, 36, Look.WHITE, true);
            }
        }
    }

    /** The plus, the level, the minus, the logo and the round, one under the other. */
    private void capsule(Canvas c, float h, int ink) {
        box(c, 0, 0, 64, h, 32, 0x8C131417);
        button(c, 32, 32, -1, true, direction > 0 && !muted);
        button(c, 32, 132, -1, false, direction < 0 && !muted);
        if (number && !muted) digits(c, 32, 82, 28, ink, false); else speaker(c, 32, 82, 30, muted ? Look.WARM : ink);
        if (logo != null) box(c, 18, 167, 46, 168.5f, 0, 0x4DF4F4F5);
    }

    private void box(Canvas c, float l, float t, float r, float b, float round, int color) {
        p.setColor(color);
        c.drawRoundRect(l, t, r, b, round, round, p);
    }

    /** The lower part of a rounded box. */
    private void fill(Canvas c, float l, float t, float r, float b, float round, float part, int color) {
        c.save();
        c.clipRect(l, b - (b - t) * part, r, b);
        box(c, l, t, r, b, round, color);
        c.restore();
    }

    /** More: how much taller it is at the top, or -1 for no background unless it's on. */
    private void button(Canvas c, float x, float y, int more, boolean plus, boolean on) {
        if (on || more >= 0) box(c, x - 24, y - 24 - Math.max(0, more), x + 24, y + 24, 24, on ? Look.WHITE : 0x8C131417);
        p.setColor(on ? 0xFF131417 : Look.WHITE);
        p.setStrokeWidth(2.2f);
        p.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(x - 7, y, x + 7, y, p);
        if (plus) c.drawLine(x, y - 7, x, y + 7, p);
    }

    private void speaker(Canvas c, float x, float y, float size, int color) {
        p.setColor(color);
        Look.speaker(c, p, x, y, size, volume, muted);
    }

    private void digits(Canvas c, float x, float y, float size, int color, boolean shaded) {
        p.setColor(color);
        p.setTypeface(Look.MEDIUM);
        p.setFontFeatureSettings("tnum");
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(size);
        if (shaded) shadow(true);
        c.drawText(String.valueOf(volume), x, y - (p.ascent() + p.descent()) / 2, p);
        shadow(false);
    }

    private void shadow(boolean on) {
        if (on) p.setShadowLayer(4, 0, 1, 0xC0000000); else p.clearShadowLayer();
    }
}
