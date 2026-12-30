// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.widget.LinearLayout;
import android.widget.TextView;
import app.molette.tv.Look;
import app.molette.tv.R;
import app.molette.tv.VolumeService;
import app.molette.tv.overlay.Spot;

/** Where the bar goes. The real one follows. */
final class PositionPage extends Page {
    private ScreenView screen;
    private TextView label;

    PositionPage(Navigator navigator) { super(navigator, R.string.position); }

    @Override Page parent() { return new DisplayPage(navigator); }

    @Override void build() {
        heading(string(R.string.position_why));
        screen = new ScreenView(activity, new Runnable() { @Override public void run() { moved(); } }, opens(new DisplayPage(navigator)));
        LinearLayout.LayoutParams p = ui.size(368, 207);
        p.topMargin = ui.dp(8);
        list.addView(screen, p);
        label = ui.text(list, "", 18, Look.MEDIUM, Look.TEXT);
        ui.spaceAbove(label, 14);
        moved();
    }

    @Override void focusStart() { screen.requestFocus(); }

    private void moved() {
        label.setText(Spot.label(activity));
        if (VolumeService.running != null) VolumeService.running.overlay.moved();
    }
}
