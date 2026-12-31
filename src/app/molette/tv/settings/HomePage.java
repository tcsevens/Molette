// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import app.molette.tv.IconView;
import app.molette.tv.MainActivity;
import app.molette.tv.Prefs;
import app.molette.tv.R;
import app.molette.tv.overlay.Bar;
import app.molette.tv.overlay.Spot;
import app.molette.tv.speaker.Speaker;

/** The first page: the four parts of the settings. */
final class HomePage extends Page {
    private final boolean keepFocus; // it's in use on the left side
    private boolean serviceOn;
    private String shownName;

    HomePage(Navigator navigator) { this(navigator, false); }

    private HomePage(Navigator navigator, boolean keepFocus) {
        super(navigator, R.string.settings);
        this.keepFocus = keepFocus;
    }

    @Override Page parent() { return null; }

    @Override int name() { return R.string.home; }

    @Override void build() {
        heading(null);
        serviceOn = control() != null;
        shownName = speakerName();
        section(IconView.SPEAKER, string(R.string.speaker), speakerChosen(), new SpeakerPage(navigator));
        String style = activity.getResources().getStringArray(R.array.styles)[Bar.style(activity)];
        section(IconView.SCREEN, string(R.string.display), style + "  ·  " + Spot.BAR.label(activity), new DisplayPage(navigator));
        section(IconView.REMOTE, string(R.string.buttons), string(R.string.buttons_about), new ButtonsPage(navigator));
        String version = activity.getString(R.string.version, MainActivity.version(activity));
        section(IconView.HEART, string(R.string.about), version, new AboutPage(navigator));
    }

    @Override void focusStart() {
        if (!keepFocus) focus(navigator.lastRow(this));
    }

    /** Shows the speaker once it's found. */
    @Override void update() {
        if (serviceOn == (control() != null) && TextUtils.equals(shownName, speakerName())) return;
        View focused = activity.getCurrentFocus();
        navigator.open(new HomePage(navigator, focused != null && focused.getParent() != list && focused.isShown()));
    }

    private static String speakerName() { return speaker() == null ? null : speaker().name; }

    /** How the speaker is chosen, and which one it is. */
    private String speakerChosen() {
        Speaker speaker = speaker();
        String fixed = Prefs.host(activity);
        if (fixed.isEmpty()) {
            String which = control() != null && speaker == null ? string(R.string.looking)
                    : speaker != null && speaker.sonos ? speaker.address : null;
            return string(R.string.automatic) + (which == null ? "" : "  ·  " + which);
        }
        if (!Prefs.picked(activity)) return string(R.string.ip) + "  ·  " + fixed;
        String which = speaker != null ? speaker.name : fixed.startsWith("http") ? string(R.string.other_brand) : fixed;
        return string(R.string.by_hand) + "  ·  " + which;
    }

    /** A taller row, with an icon. */
    private void section(int icon, String name, String about, Page to) {
        Row row = link(name, about, null, to);
        row.setMinimumHeight(ui.dp(84));
        FrameLayout tile = new FrameLayout(activity);
        StateListDrawable back = new StateListDrawable();
        back.addState(new int[] {android.R.attr.state_selected}, ui.shape(0xFFEADCCB));
        back.addState(new int[0], ui.shape(0x1AFFFFFF));
        tile.setBackground(back);
        tile.addView(new IconView(activity, icon, ui.title), new FrameLayout.LayoutParams(ui.dp(24), ui.dp(24), Gravity.CENTER));
        LinearLayout.LayoutParams p = ui.size(48, 48);
        p.rightMargin = ui.dp(18);
        row.addView(tile, 0, p);
    }
}
