// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.molette.tv.Look;

/** The pieces every page of the settings is made of. Sizes are given in dp. */
public final class Ui {
    private static final int FOCUSED = android.R.attr.state_focused, SELECTED = android.R.attr.state_selected;
    private static final int RADIUS = 14;

    final Context context;
    /** The colors of a row's texts, which change with its background. */
    final ColorStateList title = ink(Look.ON_FOCUS, Look.TEXT), soft = ink(Look.ON_FOCUS_SOFT, Look.SOFT);
    private final float density;

    public Ui(Context c) {
        context = c;
        density = c.getResources().getDisplayMetrics().density;
    }

    public int dp(float v) { return Math.round(v * density); }

    // Layout

    static LinearLayout.LayoutParams wrap() { return new LinearLayout.LayoutParams(-2, -2); }

    /** As wide as the list, a little below what's above. */
    LinearLayout.LayoutParams below() { return below(-1, 6); }

    /** With this space above. The width is in dp, unless it's one of Android's own values, which are negative. */
    LinearLayout.LayoutParams below(int width, int space) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(width < 0 ? width : dp(width), -2);
        p.topMargin = dp(space);
        return p;
    }

    LinearLayout.LayoutParams size(int width, int height) { return new LinearLayout.LayoutParams(dp(width), dp(height)); }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(context);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    /** Leaves this much space above a view that is already in place. */
    void spaceAbove(View v, int space) { ((LinearLayout.LayoutParams) v.getLayoutParams()).topMargin = dp(space); }

    // Text

    TextView text(LinearLayout to, String s, int size, Typeface face, int color) {
        TextView t = new TextView(context);
        t.setText(s);
        t.setTextSize(size);
        t.setTypeface(face);
        t.setTextColor(color);
        to.addView(t, wrap());
        return t;
    }

    TextView text(LinearLayout to, String s, int size, Typeface face, ColorStateList color) {
        TextView t = text(to, s, size, face, 0);
        t.setTextColor(color);
        return t;
    }

    private static ColorStateList ink(int focused, int usual) {
        return new ColorStateList(new int[][] {{SELECTED}, {}}, new int[] {focused, usual});
    }

    // Buttons

    /** Makes a view a button that turns white when it's in focus. */
    void pressable(View v, final Runnable action) {
        v.setBackground(whenFocused(shape(Look.FOCUS), shape(Look.CARD)));
        v.setFocusable(true);
        // Unlike focus, being selected reaches every text inside.
        v.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View on, boolean focused) { on.setSelected(focused); }
        });
        v.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View clicked) { action.run(); }
        });
    }

    static void able(View v, boolean yes) {
        v.setEnabled(yes);
        v.setFocusable(yes);
        dim(v, !yes);
    }

    static void dim(View v, boolean yes) { v.setAlpha(yes ? 0.4f : 1); }

    // Shapes

    GradientDrawable shape(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(RADIUS));
        return g;
    }

    /** With a border. */
    GradientDrawable shape(int color, int border, int borderColor) {
        GradientDrawable g = shape(color);
        g.setStroke(dp(border), borderColor);
        return g;
    }

    static StateListDrawable whenFocused(Drawable focused, Drawable usual) {
        StateListDrawable both = new StateListDrawable();
        both.addState(new int[] {FOCUSED}, focused);
        both.addState(new int[0], usual);
        return both;
    }

    /** An evening sky, in place of a film. */
    GradientDrawable sky() {
        GradientDrawable sky = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0xFF2B4A6F, 0xFFC58D77, 0xFF22384F});
        sky.setCornerRadius(dp(RADIUS));
        return sky;
    }

    /** A QR code about this wide. */
    Bitmap qrCode(String text, int width) {
        boolean[][] dark = QrCode.encode(text);
        int edge = 4, size = dark.length + 2 * edge, each = Math.max(1, dp(width) / size);
        Bitmap b = Bitmap.createBitmap(size * each, size * each, Bitmap.Config.ARGB_8888);
        b.eraseColor(0xFFFFFFFF);
        for (int y = 0; y < dark.length * each; y++) {
            for (int x = 0; x < dark.length * each; x++) {
                if (dark[y / each][x / each]) b.setPixel(edge * each + x, edge * each + y, 0xFF000000);
            }
        }
        return b;
    }
}
