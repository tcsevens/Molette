// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.molette.tv.Look;
import app.molette.tv.Prefs;
import app.molette.tv.R;
import app.molette.tv.SpeakerControl;
import app.molette.tv.overlay.BadgeView;
import app.molette.tv.overlay.Bar;
import app.molette.tv.overlay.Spot;
import app.molette.tv.overlay.VolumeView;

/** The bar as it is now, on a small TV that takes the place of the dial. */
final class Preview {
    private static final int FRAME = 0xFF4E3743;
    private static final float SCALE = 0.42f;

    private final Navigator navigator;
    private final Context context;
    private final Ui ui;
    private final boolean aboutRing; // for the page of the round
    private boolean tryMute; // shows what happens on mute
    private boolean alone; // shows the round on its own, rather than in the bar
    private VolumeView bar; // or null for the round on its own
    private TextView caption;

    Preview(Navigator navigator, boolean aboutRing) {
        this.navigator = navigator;
        this.aboutRing = aboutRing;
        context = navigator.activity;
        ui = navigator.ui;
        draw();
    }

    void tryMute(boolean yes) {
        tryMute = yes;
        update();
    }

    void alone(boolean yes) {
        if (alone == yes) return;
        alone = yes;
        draw();
    }

    /** Makes it again, after a setting changed. */
    void draw() {
        LinearLayout all = ui.column();
        all.setGravity(Gravity.CENTER);
        all.addView(screen(), ui.size(340, 196));
        View foot = new View(context);
        foot.setBackground(ui.shape(FRAME));
        LinearLayout.LayoutParams under = ui.size(90, 6);
        under.topMargin = ui.dp(12);
        all.addView(foot, under);
        caption = ui.text(all, "", 14, Look.REGULAR, Look.SOFT);
        caption.setGravity(Gravity.CENTER);
        ui.spaceAbove(caption, 18);
        navigator.side.show(all);
        update();
    }

    private FrameLayout screen() {
        FrameLayout tv = new FrameLayout(context);
        GradientDrawable sky = ui.sky();
        sky.setStroke(ui.dp(5), FRAME);
        tv.setBackground(sky);
        tv.setPadding(ui.dp(5), ui.dp(5), ui.dp(5), ui.dp(5));
        bar = alone ? null : bar();
        if (alone) tv.addView(badge(), margins(new FrameLayout.LayoutParams(ui.dp(30), ui.dp(30), BadgeView.gravity(context))));
        else tv.addView(bar, place());
        return tv;
    }

    private View badge() {
        BadgeView badge = new BadgeView(context);
        badge.ring.set(new int[] {1, 0});
        return badge;
    }

    private boolean hasRing() {
        SpeakerControl control = Page.control();
        return Prefs.isOn(context, Prefs.RING_IN_BAR) && (aboutRing || control != null && control.hasModes());
    }

    private VolumeView bar() {
        int style = Bar.style(context);
        VolumeView bar = new VolumeView(context, style, Bar.number(context), Spot.column(context) == 0, style != Bar.EDGE, hasRing());
        if (hasRing() && aboutRing && Prefs.holdsOk(context)) bar.ring().loop();
        return bar;
    }

    private FrameLayout.LayoutParams place() {
        int style = Bar.style(context);
        if (style == Bar.EDGE) {
            int side = Spot.column(context) == 0 ? Gravity.LEFT : Gravity.RIGHT;
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ui.dp(Bar.width(style)), -1, side);
            p.topMargin = p.bottomMargin = ui.dp(8);
            return p;
        }
        int width = ui.dp(Bar.width(style, hasRing()) * SCALE), height = ui.dp(Bar.height(style, hasRing()) * SCALE);
        return margins(new FrameLayout.LayoutParams(width, height, Spot.gravity(context)));
    }

    private FrameLayout.LayoutParams margins(FrameLayout.LayoutParams p) {
        p.leftMargin = p.rightMargin = p.topMargin = p.bottomMargin = ui.dp(9);
        return p;
    }

    void update() {
        boolean showsMute = Prefs.showsMute(context);
        if (bar != null) {
            show(bar, tryMute);
            bar.setVisibility(tryMute && !showsMute ? View.INVISIBLE : View.VISIBLE);
        }
        caption.setText(context.getString(caption(showsMute)));
    }

    private int caption(boolean showsMute) {
        if (alone) return R.string.ring_alone_why;
        if (aboutRing && Prefs.holdsOk(context)) return R.string.ring_bar_why;
        if (!tryMute) return R.string.preview;
        return showsMute ? R.string.preview_mute : R.string.preview_no_mute;
    }

    /** Gives a bar the speaker's volume, or an example. */
    static void show(VolumeView bar, boolean asIfMuted) {
        SpeakerControl control = Page.control();
        boolean connected = Page.speaker() != null, showsMute = Prefs.showsMute(bar.getContext());
        int volume = connected && control.volume() >= 0 ? control.volume() : 32;
        bar.set(volume, showsMute && (asIfMuted || connected && control.muted()));
        if (bar.ring() != null && connected) bar.ring().set(control.modes());
    }
}
