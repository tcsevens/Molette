// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.widget.LinearLayout;
import android.widget.TextView;
import app.molette.tv.Look;
import app.molette.tv.R;
import app.molette.tv.VolumeService;
import app.molette.tv.overlay.Spot;

/** Where the bar goes, or the notification for the sound format. The real one follows. */
final class PositionPage extends Page {
    private final Spot spot;
    private ScreenView screen;
    private TextView label;

    PositionPage(Navigator navigator, Spot spot) {
        super(navigator, R.string.position);
        this.spot = spot;
    }

    @Override Page parent() { return spot == Spot.BAR ? new DisplayPage(navigator) : new FormatPage(navigator); }

    @Override void build() {
        heading(string(R.string.position_why));
        screen = new ScreenView(activity, spot, new Runnable() { @Override public void run() { moved(); } }, opens(parent()));
        LinearLayout.LayoutParams p = ui.size(368, 207);
        p.topMargin = ui.dp(8);
        list.addView(screen, p);
        label = ui.text(list, "", 18, Look.MEDIUM, Look.TEXT);
        ui.spaceAbove(label, 14);
        moved();
    }

    @Override void focusStart() { screen.requestFocus(); }

    private void moved() {
        label.setText(spot.label(activity));
        if (VolumeService.running == null) return;
        if (spot == Spot.BAR) VolumeService.running.overlay.moved(); else VolumeService.running.overlay.demoFormat();
    }
}
