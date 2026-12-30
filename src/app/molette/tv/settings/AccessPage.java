// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.provider.Settings;
import android.widget.LinearLayout;
import app.molette.tv.R;
import app.molette.tv.VolumeService;

/** Explains how to turn the service on, then opens the TV's own page for it. */
final class AccessPage extends Page {
    AccessPage(Navigator navigator) { super(navigator, R.string.access); }

    @Override void build() {
        int why = VolumeService.enabled(activity) ? R.string.access_stuck : R.string.access_why;
        heading(activity.getString(why, string(R.string.app_name)));
        LinearLayout.LayoutParams p = ui.size(368, 207);
        p.topMargin = ui.dp(6);
        list.addView(new GuideView(activity), p);
        row(R.string.access_go, R.string.access_path, new Runnable() { @Override public void run() { openSettings(); } });
        row(R.string.later, 0, opens(new HomePage(navigator)));
    }

    /** The row after the film. */
    @Override void focusStart() { focus(1); }

    /** Carries on once it was just turned on. */
    @Override void update() {
        if (VolumeService.running != null) navigator.open(new HomePage(navigator));
    }

    private void openSettings() {
        try {
            activity.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (ActivityNotFoundException e) {
            activity.startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }
}
