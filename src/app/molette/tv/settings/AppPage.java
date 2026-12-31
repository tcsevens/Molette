// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import app.molette.tv.Apps;
import app.molette.tv.Buttons;
import app.molette.tv.Prefs;
import app.molette.tv.R;
import java.util.List;

/** Chooses the app that a button opens. */
final class AppPage extends Page {
    private int start;

    AppPage(Navigator navigator) { super(navigator, R.string.app_to_open); }

    @Override Page parent() { return new ButtonPage(navigator, Buttons.APP); }

    @Override void build() {
        heading(null);
        String chosen = Apps.chosen(activity);
        List<String> all = Apps.all(activity);
        start = Math.max(0, all.indexOf(chosen));
        for (final String app : all) {
            row(Apps.name(activity, app), null, app.equals(chosen) ? "✓" : "", new Runnable() {
                @Override public void run() {
                    Prefs.of(activity).edit().putString(Prefs.APP, app).apply();
                    navigator.open(parent());
                }
            });
        }
    }

    @Override void focusStart() { focus(start); }
}
