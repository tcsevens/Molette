// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.molette.tv.Look;
import app.molette.tv.Prefs;
import app.molette.tv.R;
import app.molette.tv.overlay.Bar;
import app.molette.tv.overlay.Spot;
import app.molette.tv.overlay.VolumeView;

/** The ten styles, four by four. The one in focus is on the left at its real size. */
final class StylePage extends Page {
    private static final int PER_LINE = 4;

    private FrameLayout stage;
    private VolumeView sample; // on the stage
    private View chosen;

    StylePage(Navigator navigator) { super(navigator, R.string.style); }

    @Override Page parent() { return new DisplayPage(navigator); }

    @Override void build() {
        heading(null);
        stage = new FrameLayout(activity);
        stage.setBackground(ui.sky());
        navigator.side.show(stage);
        String[] names = activity.getResources().getStringArray(R.array.styles);
        LinearLayout line = null;
        for (int style = 0; style < names.length; style++) {
            if (style % PER_LINE == 0) {
                line = new LinearLayout(activity);
                list.addView(line, ui.below(-1, style == 0 ? 0 : 6));
            }
            View card = card(style, names[style]);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            if (style % PER_LINE != 0) p.leftMargin = ui.dp(8);
            line.addView(card, p);
            if (style == Bar.style(activity)) chosen = card;
        }
        // Keeps the last ones as wide as the others.
        int missing = (PER_LINE - names.length % PER_LINE) % PER_LINE;
        LinearLayout.LayoutParams rest = new LinearLayout.LayoutParams(0, 1, missing);
        rest.leftMargin = ui.dp(8 * missing);
        if (missing > 0) line.addView(new View(activity), rest);
        show(Bar.style(activity));
    }

    @Override void focusStart() { chosen.requestFocus(); }

    @Override void update() { Preview.show(sample, false); }

    private View card(final int style, String name) {
        LinearLayout card = ui.column();
        card.setGravity(Gravity.CENTER);
        card.setPadding(ui.dp(8), ui.dp(10), ui.dp(8), ui.dp(8));
        ui.pressable(card, new Runnable() {
            @Override public void run() {
                Prefs.of(activity).edit().putInt(Prefs.STYLE, style).apply();
                navigator.open(new DisplayPage(navigator));
            }
        });
        card.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean focused) {
                v.setSelected(focused);
                if (focused) show(style);
            }
        });
        // A dark tile of its own, since a card in focus is white.
        FrameLayout tile = new FrameLayout(activity);
        GradientDrawable dark = ui.shape(0xFF4A5670);
        dark.setCornerRadius(ui.dp(8));
        tile.setBackground(dark);
        tile.setPadding(ui.dp(6), ui.dp(5), ui.dp(6), ui.dp(5));
        VolumeView small = new VolumeView(activity, style, Bar.number(activity), false, true, false, null);
        small.set(48, false);
        tile.addView(small, new FrameLayout.LayoutParams(-1, -1));
        card.addView(tile, new LinearLayout.LayoutParams(-1, ui.dp(76)));
        TextView label = ui.text(card, name + (style == Bar.style(activity) ? "  ✓" : ""), 13, Look.MEDIUM, ui.title);
        label.setSingleLine(true);
        ui.spaceAbove(label, 5);
        return card;
    }

    /** Shows a style at its real size. */
    private void show(int style) {
        stage.removeAllViews();
        boolean onLeft = Spot.BAR.column(activity) == 0;
        sample = new VolumeView(activity, style, Bar.number(activity), onLeft, false, false, null);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ui.dp(Bar.width(style)), ui.dp(Bar.height(style)), Gravity.CENTER);
        if (style == Bar.EDGE) {
            p.height = -1;
            p.topMargin = p.bottomMargin = ui.dp(14);
            p.gravity = onLeft ? Gravity.LEFT : Gravity.RIGHT;
        }
        stage.addView(sample, p);
        update();
    }
}
