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
import app.molette.tv.overlay.NoteView;
import app.molette.tv.overlay.Spot;
import app.molette.tv.overlay.VolumeView;
import app.molette.tv.speaker.Format;

/** The bar as it is now, on a small TV that takes the place of the dial. */
final class Preview {
    /** What the page is about: the bar as a whole, the round of the sound modes, or the sound format. */
    static final int BAR = 0, RING = 1, FORMAT = 2;

    private static final int FRAME = 0xFF4E3743;
    private static final float SCALE = 0.42f;
    private static final int EDGE = 9, EDGE_Y = 6, NOTE = 26; // in dp

    private final Navigator navigator;
    private final Context context;
    private final Ui ui;
    private final int about;
    private boolean tryMute; // shows what happens on mute
    private boolean alone; // shows the round on its own, rather than in the bar
    private VolumeView bar; // or null for the round on its own
    private NoteView note;
    private TextView caption;

    Preview(Navigator navigator, int about) {
        this.navigator = navigator;
        this.about = about;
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
        if (about == FORMAT && Prefs.isOn(context, Prefs.FORMAT_NOTE)) tv.addView(note = new NoteView(context, format()), placeNote());
        return tv;
    }

    private View badge() {
        BadgeView badge = new BadgeView(context);
        badge.ring.set(new int[] {1, 0});
        return badge;
    }

    private boolean hasRing() {
        SpeakerControl control = Page.control();
        return Prefs.isOn(context, Prefs.RING_IN_BAR) && (about == RING || control != null && control.hasModes());
    }

    /** The one of now, or an example. */
    private static Format format() {
        SpeakerControl control = Page.control();
        return control == null || control.format() == null ? Format.ATMOS : control.format();
    }

    private boolean hasLogo() {
        SpeakerControl control = Page.control();
        return Bar.logo(context) && (about == FORMAT || control != null && control.format() != null);
    }

    private VolumeView bar() {
        int style = Bar.style(context);
        VolumeView bar = new VolumeView(context, style, Bar.number(context), Spot.BAR.column(context) == 0, style != Bar.EDGE, hasRing(),
                hasLogo() ? format() : null);
        if (hasRing() && about == RING && Prefs.holdsOk(context)) bar.ring().loop();
        return bar;
    }

    private FrameLayout.LayoutParams place() {
        int style = Bar.style(context);
        if (style == Bar.EDGE) {
            int side = Spot.BAR.column(context) == 0 ? Gravity.LEFT : Gravity.RIGHT;
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ui.dp(Bar.width(style)), -1, side);
            p.topMargin = p.bottomMargin = ui.dp(8);
            return p;
        }
        int width = ui.dp(Bar.width(style, hasRing(), hasLogo()) * SCALE);
        int height = ui.dp(Bar.height(style, hasRing(), hasLogo()) * SCALE);
        return margins(new FrameLayout.LayoutParams(width, height, Spot.BAR.gravity(context)));
    }

    private FrameLayout.LayoutParams margins(FrameLayout.LayoutParams p) {
        p.leftMargin = p.rightMargin = ui.dp(EDGE);
        p.topMargin = p.bottomMargin = ui.dp(EDGE_Y);
        return p;
    }

    /** Out of the bar's way: beside it, or above or below it in the middle. */
    private FrameLayout.LayoutParams placeNote() {
        int height = ui.dp(NOTE);
        FrameLayout.LayoutParams p = margins(new FrameLayout.LayoutParams(note.width(height), height, Spot.FORMAT.gravity(context)));
        int column = Spot.FORMAT.column(context);
        if (column != Spot.BAR.column(context)) return p;
        int style = Bar.style(context);
        float width = Bar.width(style, hasRing(), hasLogo()) * SCALE, tall = Bar.height(style, hasRing(), hasLogo()) * SCALE;
        if (column != 1) p.leftMargin = p.rightMargin = ui.dp(2 * EDGE + width);
        else if (tall > 60) p.leftMargin = ui.dp(2 * EDGE + width) + p.width; // half of it moves what's centered
        else if (Spot.FORMAT.row(context) == Spot.BAR.row(context)) p.topMargin = p.bottomMargin = ui.dp(2 * EDGE + tall);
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
        if (about == RING && Prefs.holdsOk(context)) return R.string.ring_bar_why;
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
