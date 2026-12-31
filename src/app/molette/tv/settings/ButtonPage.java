// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import app.molette.tv.Apps;
import app.molette.tv.Buttons;
import app.molette.tv.Keys;
import app.molette.tv.Look;
import app.molette.tv.R;
import app.molette.tv.VolumeService;

/** Chooses the button for one of the roles in {@link Buttons}. */
final class ButtonPage extends Page {
    private static final int GIVE_UP_MS = 10000;

    // In the order of the roles.
    static final int[] NAMES = {R.string.role_mute, R.string.role_power, R.string.night, R.string.voice, R.string.role_app};
    private static final int[] WHY = {R.string.mute_why, R.string.power_why, R.string.mode_why, R.string.mode_why, R.string.app_why};
    private static final int[] CHOSEN = {R.string.mute_has, R.string.power_has, R.string.night_has, R.string.voice_has, R.string.app_none};

    private final int role;

    private final Runnable tooLate = new Runnable() {
        @Override public void run() {
            stopLearning();
            say(role == Buttons.POWER ? R.string.power_none : R.string.learn_none, Look.WARM);
        }
    };

    ButtonPage(Navigator navigator, int role) {
        super(navigator, NAMES[role]);
        this.role = role;
    }

    @Override Page parent() { return new ButtonsPage(navigator); }

    @Override void build() {
        boolean has = Buttons.isChosen(activity, role), power = role == Buttons.POWER;
        String button = Buttons.name(activity, role), app = role == Buttons.APP ? Apps.chosen(activity) : null;
        if (!has) heading(string(WHY[role]));
        else if (app == null) heading(activity.getString(CHOSEN[role], button));
        else heading(activity.getString(R.string.app_has, button, Apps.name(activity, app)));
        if (role == Buttons.APP) {
            String now = app == null ? string(R.string.pick) : Apps.name(activity, app);
            row(string(R.string.app_to_open), null, now, opens(new AppPage(navigator)));
        }
        if (power) addToHeading("\n\n" + string(R.string.power_real));
        row(has ? R.string.choose_other : R.string.choose, 0, new Runnable() { @Override public void run() { learn(); } });
        if (has) {
            row(R.string.remove, R.string.remove_why, new Runnable() {
                @Override public void run() {
                    Buttons.forget(activity, role);
                    navigator.open(new ButtonsPage(navigator));
                }
            });
        }
        if (power) row(R.string.power_test, R.string.power_test_why, new Runnable() { @Override public void run() { tryPower(); } });
    }

    /** For an app, on what's still missing. */
    @Override void focusStart() { focus(role == Buttons.APP && Apps.chosen(activity) != null ? 1 : 0); }

    @Override void pause() { stopLearning(); }

    @Override void leave() { stopLearning(); }

    /** Waits for a button to be pressed. */
    private void learn() {
        if (VolumeService.running == null) {
            say(R.string.service_first, Look.WARM);
            return;
        }
        say(R.string.learn_now, Look.TEXT);
        navigator.handler.removeCallbacks(tooLate);
        navigator.handler.postDelayed(tooLate, GIVE_UP_MS);
        VolumeService.running.keys.learn(role, new Keys.Learner() {
            @Override public void learned(boolean done) {
                if (done) navigator.open(new ButtonPage(navigator, role)); else say(R.string.learn_needed, Look.WARM);
            }
        });
    }

    private void stopLearning() {
        navigator.handler.removeCallbacks(tooLate);
        if (VolumeService.running != null) VolumeService.running.keys.stopLearning();
    }

    private void tryPower() {
        if (VolumeService.running == null) say(R.string.service_first, Look.WARM);
        else if (!VolumeService.running.keys.sleep()) say(R.string.power_no, Look.WARM);
    }
}
