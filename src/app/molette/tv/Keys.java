// SPDX-License-Identifier: MIT
package app.molette.tv;

import android.accessibilityservice.AccessibilityService;
import android.os.Build;
import android.os.Handler;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.KeyEvent;
import app.molette.tv.overlay.Overlay;
import java.util.HashSet;
import java.util.Set;

/**
 * Decides what the remote's keys do. Everything here is on the main thread.
 * A key is either kept, press and release alike, or left to the app being watched.
 */
public final class Keys {
    /** Hears about the next button pressed, once. */
    public interface Learner {
        /** Done is false if that button can't be used, and it goes on listening. */
        void learned(boolean done);
    }

    private static final int HOLD_MS = 400, REPEAT_MS = 150, LONGEST_HOLD_MS = 8000; // of a volume key
    private static final int JUST_WOKEN_MS = 1500;
    private static final int GLOBAL_ACTION_DPAD_CENTER = 20; // from Android 13

    private final AccessibilityService service;
    private final Handler ui;
    private final SpeakerControl control;
    private final Overlay overlay;

    private int held; // the volume key that's down: 1, -1 or 0
    private long heldSince;
    private final Set<Integer> taken = new HashSet<>(); // keys whose press was kept, so their release is too

    private boolean okHeld; // kept from the app until it's clear what it's for
    private long replayedAt = -10000; // when it was given back

    private boolean turnOff; // once the power button is released
    private long wokenAt = -10000;

    private Learner learner;
    private int learnFor; // one of the roles in Buttons

    private final Runnable repeat = new Runnable() {
        @Override public void run() {
            if (held == 0) return;
            long since = SystemClock.uptimeMillis() - heldSince;
            if (since > LONGEST_HOLD_MS) { // the release got lost
                release();
                return;
            }
            control.stepHeld(held, since);
            ui.postDelayed(this, REPEAT_MS);
        }
    };

    private final Runnable openPanel = new Runnable() {
        @Override public void run() { openPanel(); }
    };

    Keys(AccessibilityService service, Handler ui, SpeakerControl control, Overlay overlay) {
        this.service = service;
        this.ui = ui;
        this.control = control;
        this.overlay = overlay;
    }

    /** Whether the key is kept from the app. */
    boolean onKey(KeyEvent e) {
        int code = e.getKeyCode(), id = Buttons.id(e);
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN, first = e.getRepeatCount() == 0;
        if (!down && taken.remove(id)) return true;
        if (down && first) taken.remove(id); // its last release got lost
        if (learner != null && down) {
            if (first) learn(code, id);
            return true;
        }
        if (id == Buttons.chosen(service, Buttons.POWER)) {
            if (first) power(down);
            return true;
        }
        if (id == Buttons.chosen(service, Buttons.APP) && Apps.chosen(service) != null) {
            if (down && first) {
                Journal.add("Key: opens an app");
                Apps.open(service, Apps.chosen(service));
            }
            return true;
        }
        for (int role = Buttons.NIGHT; role <= Buttons.VOICE; role++) {
            int mode = Buttons.mode(role);
            if (id != Buttons.chosen(service, role) || control.speaker() == null || control.lacks(mode)) continue;
            if (down && first) control.toggleMode(mode, !overlay.panelOpen());
            return true;
        }
        if (code == KeyEvent.KEYCODE_VOLUME_MUTE || id == Buttons.chosen(service, Buttons.MUTE)) return muteKey(down, first);
        if (code == KeyEvent.KEYCODE_VOLUME_UP) return volumeKey(1, down, first);
        if (code == KeyEvent.KEYCODE_VOLUME_DOWN) return volumeKey(-1, down, first);
        return panelKey(e, down);
    }

    // Volume and mute

    private boolean muteKey(boolean down, boolean first) {
        boolean connected = control.speaker() != null;
        if (down && first) {
            log("mute", connected);
            control.toggleMute();
        }
        return connected;
    }

    private boolean volumeKey(int direction, boolean down, boolean first) {
        boolean connected = control.speaker() != null;
        if (!down) {
            if (held != 0) Journal.add("Released after " + (SystemClock.uptimeMillis() - heldSince) + " ms");
            release();
            return connected;
        }
        if (first) log(direction > 0 ? "volume up" : "volume down", connected);
        if (!connected || !first) return connected;
        // The system doesn't pass on repeats while a key is held, so make them here.
        held = direction;
        heldSince = SystemClock.uptimeMillis();
        control.keyHeld();
        control.step(direction);
        ui.removeCallbacks(repeat);
        ui.postDelayed(repeat, HOLD_MS);
        return true;
    }

    private void release() {
        held = 0;
        control.keyReleased();
        ui.removeCallbacks(repeat);
    }

    private static void log(String key, boolean connected) {
        Journal.add("Key: " + key + (connected ? "" : ", left to the box"));
    }

    // OK held on the bar, and the panel it opens

    private boolean panelKey(KeyEvent e, boolean down) {
        boolean ok = Buttons.isOk(e.getKeyCode());
        if (ok && e.getDeviceId() == -1 && SystemClock.uptimeMillis() - replayedAt < 1000) return false; // the one given back below
        if (!down) return ok && okReleased();
        if (ok && MainActivity.onVolume && !overlay.panelOpen()) return false; // held on the app's own + or −
        if (ok && okHeld) return true;
        if (overlay.panelOpen()) return inPanel(e);
        if (!ok || e.getRepeatCount() > 0 || !Prefs.holdsOk(service) || !overlay.holdRing()) return false;
        ui.postDelayed(openPanel, Overlay.HOLD_OK_MS);
        // Before Android 13 a press can't be given back, so the app gets it either way.
        okHeld = Build.VERSION.SDK_INT >= 33;
        return okHeld;
    }

    /** A short press goes back to the app. */
    private boolean okReleased() {
        ui.removeCallbacks(openPanel);
        if (!overlay.panelOpen()) overlay.letGoOfRing();
        if (!okHeld) return false;
        okHeld = false;
        replayedAt = SystemClock.uptimeMillis();
        if (!service.performGlobalAction(GLOBAL_ACTION_DPAD_CENTER)) Journal.add("Can't give OK back to the app");
        overlay.close();
        return true;
    }

    private void openPanel() {
        if (okHeld) {
            okHeld = false;
            taken.add(KeyEvent.KEYCODE_DPAD_CENTER);
            taken.add(KeyEvent.KEYCODE_ENTER);
            taken.add(KeyEvent.KEYCODE_NUMPAD_ENTER);
        }
        overlay.openPanel();
    }

    private boolean inPanel(KeyEvent e) {
        int code = e.getKeyCode();
        if (code == KeyEvent.KEYCODE_BACK) {
            overlay.close();
        } else if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
            overlay.panelTo(code == KeyEvent.KEYCODE_DPAD_LEFT ? 0 : 1);
        } else if (Buttons.isOk(code)) {
            int mode = overlay.panelChoice();
            if (e.getRepeatCount() == 0 && mode >= 0) control.toggleMode(mode, false);
            overlay.keepPanel();
        } else if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
            overlay.keepPanel();
        } else {
            overlay.fadeOut();
            return false;
        }
        taken.add(Buttons.id(e));
        return true;
    }

    // Power

    void screenTurnedOn() { wokenAt = SystemClock.uptimeMillis(); }

    /** Off on release, so that the end of the press doesn't wake it again. On right away. */
    @SuppressWarnings("deprecation")
    private void power(boolean down) {
        if (!down) {
            if (turnOff) sleep();
            turnOff = false;
            return;
        }
        PowerManager power = service.getSystemService(PowerManager.class);
        // The press that woke the box up isn't one to turn it off.
        turnOff = power.isInteractive() && SystemClock.uptimeMillis() - wokenAt > JUST_WOKEN_MS;
        Journal.add("Key: power, " + (turnOff ? "awake" : "asleep or just woken"));
        if (power.isInteractive()) return;
        power.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "volume:wake").acquire(3000);
    }

    /** Puts the box to sleep, and with it the TV, over HDMI-CEC. False if this Android can't. */
    public boolean sleep() {
        boolean ok = Build.VERSION.SDK_INT >= 28 && service.performGlobalAction(8); // GLOBAL_ACTION_LOCK_SCREEN
        Journal.add(ok ? "Going to sleep" : "Can't go to sleep");
        return ok;
    }

    // Choosing a button

    /** Gives the next button pressed this role, one of those in {@link Buttons}. Back gives up. */
    public void learn(int role, Learner learner) {
        learnFor = role;
        this.learner = learner;
    }

    public void stopLearning() { learner = null; }

    private void learn(int code, int id) {
        taken.add(id);
        if (!Buttons.isFree(code)) {
            learner.learned(false);
            return;
        }
        Learner to = learner;
        learner = null;
        if (code != KeyEvent.KEYCODE_BACK) {
            Buttons.choose(service, learnFor, id);
            Journal.add("Button chosen for " + Buttons.KEYS[learnFor] + ": " + id);
        }
        to.learned(true);
    }
}
