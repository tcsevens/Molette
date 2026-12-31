// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.view.Gravity;
import android.widget.LinearLayout;
import app.molette.tv.Apps;
import app.molette.tv.Buttons;
import app.molette.tv.Prefs;
import app.molette.tv.R;

/** What the remote's buttons do. */
final class ButtonsPage extends Page {
    private Row perPress;

    ButtonsPage(Navigator navigator) { super(navigator, R.string.buttons); }

    @Override void build() {
        heading(string(R.string.buttons_why));
        LinearLayout holder = new LinearLayout(activity);
        holder.setGravity(Gravity.CENTER);
        holder.addView(new RemoteView(activity), ui.size(RemoteView.WIDTH, RemoteView.HEIGHT));
        navigator.side.show(holder);
        perPress = row(string(R.string.step), string(R.string.limit_keys), "", new Runnable() {
            @Override public void run() { setStep(Prefs.step(activity) >= Prefs.MOST_STEP ? 1 : Prefs.step(activity) + 1); }
        });
        adjustable(perPress, new Adjuster() {
            @Override public void adjust(int direction) { setStep(Prefs.step(activity) + direction); }
        });
        setStep(Prefs.step(activity));
        for (int role = 0; role < Buttons.KEYS.length; role++) {
            String name = string(ButtonPage.NAMES[role]);
            if (lacks(Buttons.mode(role))) locked(name, null, R.string.exclusive);
            else {
                String button = Buttons.isChosen(activity, role) ? Buttons.name(activity, role) : string(R.string.pick);
                String app = role == Buttons.APP ? Apps.chosen(activity) : null;
                link(name, app == null ? null : Apps.name(activity, app), button, new ButtonPage(navigator, role));
            }
        }
    }

    @Override void focusStart() {
        focus(navigator.lastRow(this));
        if (list.getFocusedChild() == null) focus(0);
    }

    private void setStep(int to) {
        to = Math.max(1, Math.min(Prefs.MOST_STEP, to));
        Prefs.of(activity).edit().putInt(Prefs.STEP, to).apply();
        perPress.setValue("‹  +" + to + "  ›");
    }
}
