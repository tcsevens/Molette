// SPDX-License-Identifier: MIT
package app.molette.tv;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

/** Sends volume keys to the speaker, and draws its real volume whatever changed it. */
public final class VolumeService extends AccessibilityService implements Speaker.Listener {
    static volatile VolumeService running;

    /** What a button can be chosen for, as saved: mute, the TV's power, and the two sound modes. */
    static final String[] KEYS = {"muteKey", "powerKey", "nightKey", "voiceKey"};

    /** Hears about the next button pressed, once. */
    interface Learner {
        /** Done is false if that button can't be used, and it goes on listening. */
        void learned(boolean done);
    }

    // What the settings page shows.
    volatile int error; // a text, or 0
    volatile boolean searching = true;
    private volatile long lostAt = SystemClock.uptimeMillis();
    volatile int limit = -1; // the volume limit: 100 without, or -1 if this speaker can't
    boolean limiting, limitRefused;
    Learner learner; // main thread
    String learnFor; // the setting that gets the button

    static final int OK_MS = 500;
    private static final int HOLD_MS = 400, REPEAT_MS = 150, LONGEST_HOLD_MS = 8000;
    private static final int SHOWN_MS = 2000, PANEL_MS = 7000, REPLAY_OK = 20 /* GLOBAL_ACTION_DPAD_CENTER, from Android 13 */, FADE_MS = 180, RENEW_MS = 120000, RETRY_MS = 10000, SOON_MS = 2000, PATIENCE_MS = 40000, POLL_MS = 2000;

    private static final String NONE = "none found";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private HandlerThread thread;
    private Handler net;
    private Speaker.Events events;
    private volatile Speaker speaker; // null while there's none to control
    private String silent, lastError; // net thread: one that makes no announcements, and what was last logged

    // Main thread only.
    int volume = -1;
    boolean muted;
    private static final int REFUSED_MS = 8000;
    private long refusedAt = -REFUSED_MS;
    final int[] modes = {-1, -1}; // night sound and speech enhancement: on, off, or -1 without
    private int held, pending, swallow = -1;
    private boolean sending, turnOff;
    private long heldSince, commandedAt = -10000, wokenAt = -10000;
    private View view; // the bar, or a badge
    private PanelView side; // beside the bar
    private boolean fading;
    private int at, busy = -1, refusedMode = -1; // the panel's row, and the modes being changed or refused
    private boolean okHeld; // kept from the app until it's clear what it's for
    private long replayedAt = -10000;
    private final Set<Integer> taken = new HashSet<>(); // keys used by the panel, whose release belongs to it too

    private final Runnable openPanel = new Runnable() {
        @Override public void run() { openPanel(); }
    };

    private final Runnable connect = new Runnable() {
        @Override public void run() { connect(); }
    };
    private final Runnable hide = new Runnable() {
        @Override public void run() { fadeOut(); }
    };
    private final Runnable repeat = new Runnable() {
        @Override public void run() {
            if (held == 0) return;
            if (SystemClock.uptimeMillis() - heldSince > LONGEST_HOLD_MS) { // the release got lost
                held = 0;
                return;
            }
            change(held * faster((int) (SystemClock.uptimeMillis() - heldSince) / 700));
            ui.postDelayed(this, REPEAT_MS);
        }
    };
    private final BroadcastReceiver wake = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            wokenAt = SystemClock.uptimeMillis();
            reconnect();
        }
    };

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("settings", MODE_PRIVATE); }

    @Override protected void onServiceConnected() {
        if (thread != null) return;
        thread = new HandlerThread("sonos");
        thread.start();
        net = new Handler(thread.getLooper());
        registerReceiver(wake, new IntentFilter(Intent.ACTION_SCREEN_ON));
        running = this;
        Journal.open(new java.io.File(getFilesDir(), "journal.txt"));
        language();
        Journal.add("Service started");
        Speaker.finder = new Mdns(this);
        reconnect();
    }

    void reconnect() {
        if (net == null) return;
        net.removeCallbacks(connect);
        net.post(connect);
    }

    /** After another speaker was chosen. */
    void choose() {
        drop();
        error = 0;
        searching = true;
        lostAt = SystemClock.uptimeMillis();
        reconnect();
    }

    /** Whether the speaker just refused a sound mode. */
    boolean refused() { return SystemClock.uptimeMillis() - refusedAt < REFUSED_MS; }

    private void drop() {
        final Speaker old = speaker;
        speaker = null;
        limit = -1;
        if (old != null) lostAt = SystemClock.uptimeMillis();
        if (old != null) net.post(new Runnable() { @Override public void run() { old.close(); } });
        ui.post(new Runnable() { @Override public void run() { if (side != null) removeView(); } }); // nothing left to choose
    }

    /** Whether the speaker has been looked for long enough to offer help. */
    boolean late() { return speaker == null && SystemClock.uptimeMillis() - lostAt > PATIENCE_MS; }

    /** Sets how loud 100 is, on the speaker itself. */
    void setLimit(final int next) {
        final Speaker to = speaker;
        if (to == null || limiting) return;
        limiting = true;
        limitRefused = false;
        net.post(new Runnable() {
            @Override public void run() {
                boolean no = false;
                int now = -1;
                try {
                    now = to.limit(next);
                    limit = next;
                    Journal.add("Volume limit " + next + " %, volume " + now);
                } catch (IOException | RuntimeException e) {
                    no = true;
                    Journal.add("Volume limit " + next + " % refused: " + e.getMessage());
                    limit = to.limit();
                }
                final boolean refused = no;
                final int volumeNow = now;
                ui.post(new Runnable() {
                    @Override public void run() {
                        limiting = false;
                        limitRefused = refused;
                        if (refused) return;
                        volume = volumeNow;
                        commandedAt = SystemClock.uptimeMillis(); // its announcement isn't news
                    }
                });
            }
        });
    }

    /** The one in use, or null. */
    Speaker speaker() { return speaker; }

    /** Finds the speaker, signs up to its announcements, and keeps doing so. */
    private void connect() {
        net.removeCallbacks(connect);
        long next = RETRY_MS;
        try {
            Speaker now = speaker;
            String saved = prefs(this).getString("host", "");
            if (now == null || !saved.isEmpty() && !saved.equals(now.address)) {
                now = saved.isEmpty() ? Speaker.find() : Speaker.open(saved);
                if (now == null) throw new IOException(NONE);
            }
            if (now == speaker && now.withoutUpnp()) {
                Speaker better = now.again();
                if (better != null) {
                    now.close();
                    now = better;
                }
            }
            final boolean other = speaker != now;
            final int volumeNow = now.volume();
            final boolean mutedNow = now.muted();
            final int night = now.mode(Speaker.NIGHT), voice = now.mode(Speaker.VOICE);
            limit = now.limit();
            ui.post(new Runnable() {
                @Override public void run() {
                    modes[Speaker.NIGHT] = night;
                    modes[Speaker.VOICE] = voice;
                    refreshSide();
                }
            });
            if (other) {
                ui.post(new Runnable() {
                    // Before signing up, so that the first announcement isn't taken for a change.
                    @Override public void run() { volume = volumeNow; muted = mutedNow; }
                });
                Journal.add("Connected: " + now.model + ", " + now.address + ", volume " + volumeNow + ", night " + night + ", voice " + voice + ", limit " + limit + (now.withoutUpnp() ? ", local API" : ""));
            }
            if (events == null) events = new Speaker.Events(this);
            next = RENEW_MS;
            if (!now.address.equals(silent)) {
                try {
                    events.subscribe(now);
                } catch (IOException e) {
                    if (now.sonos) throw e;
                    silent = now.address;
                    Journal.add("No announcements from this one (" + e.getMessage() + "), reading the volume every 2 s");
                }
            }
            if (now.address.equals(silent)) {
                next = POLL_MS;
                if (!other) changed(now, volumeNow, mutedNow ? 1 : 0, -1, -1);
            }
            speaker = now;
            error = 0;
            lastError = null;
        } catch (IOException | RuntimeException e) {
            drop(); // keys go back to the box until it answers
            error = NONE.equals(e.getMessage()) ? R.string.not_found : R.string.no_answer;
            String what = "Not connected: " + e;
            if (!what.equals(lastError)) Journal.add(what);
            lastError = what;
            if (!late()) next = SOON_MS;
        }
        searching = false;
        net.postDelayed(connect, next);
    }

    @Override protected boolean onKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        // The release of a button that was just learned belongs to it too.
        if (swallow != -1 && !down && id(e) == swallow) {
            swallow = -1;
            return true;
        }
        if (!down && taken.remove(id(e))) return true;
        if (down) taken.remove(id(e)); // its release got lost
        if (learner != null && down) {
            if (e.getRepeatCount() == 0) learn(e);
            return true;
        }
        if (id(e) == prefs(this).getInt("powerKey", 0)) {
            power(down, e.getRepeatCount());
            return true;
        }
        for (int mode = 0; mode < 2; mode++) {
            if (id(e) != prefs(this).getInt(KEYS[2 + mode], 0) || speaker == null || modes[mode] < 0) continue;
            if (down && e.getRepeatCount() == 0) toggleMode(mode, !panelOpen());
            return true;
        }
        boolean up = code == KeyEvent.KEYCODE_VOLUME_UP;
        boolean mute = code == KeyEvent.KEYCODE_VOLUME_MUTE || id(e) == prefs(this).getInt("muteKey", 0);
        if (!up && !mute && code != KeyEvent.KEYCODE_VOLUME_DOWN) return panelKey(e, down);
        if (!down && !mute) {
            if (held != 0) {
                pending = Math.max(-8, Math.min(8, pending)); // stop soon, even if the speaker answers slowly
                Journal.add("Released after " + (SystemClock.uptimeMillis() - heldSince) + " ms");
            }
            held = 0;
            ui.removeCallbacks(repeat);
        }
        if (down && e.getRepeatCount() == 0) Journal.add("Key: " + (mute ? "mute" : up ? "volume up" : "volume down") + (speaker == null ? ", left to the box" : ""));
        if (speaker == null) return false;
        if (!down || e.getRepeatCount() > 0) return true;
        if (mute) {
            toggleMute();
            return true;
        }
        // The system doesn't pass on repeats while a key is held, so make them here.
        held = up ? 1 : -1;
        heldSince = SystemClock.uptimeMillis();
        step(held);
        ui.removeCallbacks(repeat);
        ui.postDelayed(repeat, HOLD_MS);
        return true;
    }

    static final String OK_HOLD = "holdOk";

    /** Whether holding OK opens the panel: it can be turned off. */
    static boolean holdsOk(Context c) { return prefs(c).getBoolean(OK_HOLD, true); }

    /** Holding OK while the bar is there opens the panel. A short press still goes to the app. */
    private boolean panelKey(KeyEvent e, boolean down) {
        int code = e.getKeyCode();
        boolean ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER;
        if (ok && e.getDeviceId() == -1 && SystemClock.uptimeMillis() - replayedAt < 1000) return false; // the one given back below
        if (ok && !down) {
            ui.removeCallbacks(openPanel);
            if (!panelOpen()) hold(false);
            if (!okHeld) return false;
            okHeld = false;
            replayedAt = SystemClock.uptimeMillis();
            if (!performGlobalAction(REPLAY_OK)) Journal.add("Can't give OK back to the app");
            ui.removeCallbacks(hide);
            fadeOut();
            return true;
        }
        if (!down) return false;
        if (ok && MainActivity.onVolume && !panelOpen()) return false; // held on the app's own + or −
        if (ok && okHeld) return true;
        if (panelOpen()) {
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT:
                    int to = code == KeyEvent.KEYCODE_DPAD_LEFT ? 0 : 1;
                    if (modes[to] >= 0) at = to;
                    break;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER:
                    if (e.getRepeatCount() == 0 && busy < 0 && modes[at] >= 0) toggleMode(at, false);
                    break;
                case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN:
                    break;
                case KeyEvent.KEYCODE_BACK:
                    taken.add(id(e));
                    ui.removeCallbacks(hide);
                    fadeOut();
                    return true;
                default:
                    fadeOut();
                    return false;
            }
            taken.add(id(e));
            refreshSide();
            appear();
            return true;
        }
        if (!ok || e.getRepeatCount() > 0 || fading || !(view instanceof VolumeView) || !hasModes() || !holdsOk(this)) return false;
        ui.postDelayed(openPanel, OK_MS);
        hold(true);
        ui.removeCallbacks(hide);
        ui.postDelayed(hide, SHOWN_MS);
        // Before Android 13 a press can't be given back, so the app gets it either way.
        okHeld = Build.VERSION.SDK_INT >= 33;
        return okHeld;
    }

    private Resources own; // in the language chosen

    @Override public Resources getResources() { return own != null ? own : super.getResources(); }

    void language() { own = Lang.which(this) == 0 ? null : Lang.wrap(getBaseContext()).getResources(); }

    private void hold(boolean on) {
        if (!(view instanceof VolumeView) || ((VolumeView) view).ring() == null) return;
        ((VolumeView) view).ring().hold(on);
        view.invalidate();
    }

    boolean hasModes() { return speaker != null && (modes[0] >= 0 || modes[1] >= 0); }

    private boolean panelOpen() { return side != null && !fading; }

    private void openPanel() {
        if (okHeld) {
            okHeld = false;
            taken.add(KeyEvent.KEYCODE_DPAD_CENTER);
            taken.add(KeyEvent.KEYCODE_ENTER);
            taken.add(KeyEvent.KEYCODE_NUMPAD_ENTER);
        }
        if (!(view instanceof VolumeView) || !hasModes()) return;
        at = modes[0] >= 0 ? 0 : 1;
        refusedMode = -1;
        beside();
        appear();
    }

    private void refreshSide() {
        if (side != null) side.set(modes, at, busy, refusedMode);
        if (!(view instanceof VolumeView) || ((VolumeView) view).ring() == null) return;
        ((VolumeView) view).ring().set(modes);
        view.invalidate();
    }

    /** Buttons Android has no name for are told apart by their scan code, kept negative. */
    private static int id(KeyEvent e) {
        return e.getKeyCode() != KeyEvent.KEYCODE_UNKNOWN ? e.getKeyCode() : -1000 - e.getScanCode();
    }

    private void learn(KeyEvent e) {
        Learner to = learner;
        swallow = id(e);
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_BACK:
                learner = null;
                to.learned(true);
                return;
            // The remote would be unusable without these.
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_HOME: case KeyEvent.KEYCODE_POWER: case KeyEvent.KEYCODE_SLEEP:
            case KeyEvent.KEYCODE_WAKEUP: case KeyEvent.KEYCODE_VOLUME_UP: case KeyEvent.KEYCODE_VOLUME_DOWN:
                to.learned(false);
                return;
            default:
        }
        learner = null;
        SharedPreferences.Editor edit = prefs(this).edit();
        for (String other : KEYS) if (prefs(this).getInt(other, 0) == id(e)) edit.remove(other); // a button does one thing
        edit.putInt(learnFor, id(e)).apply();
        Journal.add("Button chosen for " + learnFor + ": " + id(e));
        to.learned(true);
    }

    /** The name of the button chosen for something. */
    static String keyName(Context c, String key) {
        int id = prefs(c).getInt(key, 0);
        if (id == 0) return "";
        if (id <= -1000) return c.getString(R.string.key_other, String.valueOf(-1000 - id));
        switch (id) {
            case KeyEvent.KEYCODE_VOLUME_MUTE: return c.getString(R.string.mute);
            case KeyEvent.KEYCODE_ASSIST: case KeyEvent.KEYCODE_VOICE_ASSIST: case KeyEvent.KEYCODE_SEARCH: return "Assistant";
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: return c.getString(R.string.key_play);
            case KeyEvent.KEYCODE_SETTINGS: return c.getString(R.string.settings);
            case KeyEvent.KEYCODE_BOOKMARK: return c.getString(R.string.key_favorite);
            case KeyEvent.KEYCODE_TV_INPUT: return c.getString(R.string.key_input);
            case KeyEvent.KEYCODE_MENU: return "Menu";
            case KeyEvent.KEYCODE_PROG_RED: return c.getString(R.string.key_red);
            case KeyEvent.KEYCODE_PROG_GREEN: return c.getString(R.string.key_green);
            case KeyEvent.KEYCODE_PROG_YELLOW: return c.getString(R.string.key_yellow);
            case KeyEvent.KEYCODE_PROG_BLUE: return c.getString(R.string.key_blue);
            default: return c.getString(R.string.key_other, KeyEvent.keyCodeToString(id).replace("KEYCODE_", "").replace('_', ' ').toLowerCase(java.util.Locale.ROOT));
        }
    }

    /** Whether the person turned it on. Android may still be starting it. */
    static boolean enabled(Context c) {
        if (running != null) return true;
        ComponentName us = new ComponentName(c, VolumeService.class);
        String on = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (on != null) for (String each : on.split(":")) if (us.equals(ComponentName.unflattenFromString(each))) return true;
        return false;
    }

    static boolean showsMute(Context c) { return prefs(c).getBoolean("showMute", true); }

    /** Puts the box to sleep, and with it the TV, over HDMI-CEC. False if this Android can't. */
    boolean sleep() {
        boolean ok = Build.VERSION.SDK_INT >= 28 && performGlobalAction(8); // GLOBAL_ACTION_LOCK_SCREEN
        Journal.add(ok ? "Going to sleep" : "Can't go to sleep");
        return ok;
    }

    /** Off on release, so that the end of the press doesn't wake it again. On right away. */
    @SuppressWarnings("deprecation")
    private void power(boolean down, int repeats) {
        PowerManager power = getSystemService(PowerManager.class);
        if (down) {
            if (repeats > 0) return;
            // The press that woke the box up isn't one to turn it off.
            boolean awake = power.isInteractive() && SystemClock.uptimeMillis() - wokenAt > 1500;
            Journal.add("Key: power, " + (awake ? "awake" : "asleep or just woken"));
            turnOff = awake;
            if (!power.isInteractive()) {
                power.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "volume:wake").acquire(3000);
            }
        } else if (turnOff) {
            turnOff = false;
            sleep();
        }
    }

    /** Presses made while the speaker is still answering are added up and sent together. */
    /** The step while a key is held: more and more, but never so much that it reaches the top before it can be let go. */
    private int faster(int times) { return Math.min(5, prefs(this).getInt("step", 2) * (1 + times)); }

    /** From the app's own + and −, held for this long. */
    void stepHeld(int direction, long ms) { change(direction * faster((int) (ms / 700))); }

    void step(int direction) { change(direction * prefs(this).getInt("step", 2)); }

    private void change(int by) {
        pending += by;
        if (!sending) send();
    }

    private void send() {
        final Speaker to = speaker;
        final int by = pending;
        pending = 0;
        if (to == null || by == 0) return;
        sending = true;
        final long asked = SystemClock.uptimeMillis();
        final boolean unmute = muted && by > 0;
        net.post(new Runnable() {
            @Override public void run() {
                int result = -1;
                try {
                    if (unmute) to.mute(false);
                    result = to.adjust(by);
                } catch (IOException | RuntimeException e) {
                    failed(e);
                }
                final int now = result;
                ui.post(new Runnable() {
                    @Override public void run() {
                        sending = false;
                        if (now < 0) {
                            pending = 0;
                            return;
                        }
                        commandedAt = SystemClock.uptimeMillis();
                        if (commandedAt - asked > 400) Journal.add("Slow answer: " + (commandedAt - asked) + " ms");
                        volume = now;
                        if (unmute) muted = false;
                        show();
                        if (view instanceof VolumeView) ((VolumeView) view).pressed(by > 0 ? 1 : -1);
                        send();
                    }
                });
            }
        });
    }

    void toggleMute() {
        final Speaker to = speaker;
        if (to == null) return;
        net.post(new Runnable() {
            @Override public void run() {
                try {
                    final boolean on = !to.muted();
                    to.mute(on);
                    ui.post(new Runnable() {
                        @Override public void run() {
                            commandedAt = SystemClock.uptimeMillis();
                            muted = on;
                            if (showsMute(VolumeService.this)) show();
                        }
                    });
                } catch (IOException | RuntimeException e) {
                    failed(e);
                }
            }
        });
    }

    /** Turns night sound or speech enhancement on or off. */
    void toggleMode(final int which, final boolean say) {
        final Speaker to = speaker;
        if (to == null) return;
        busy = which;
        refusedMode = -1;
        refreshSide();
        net.post(new Runnable() {
            @Override public void run() {
                change();
                ui.post(new Runnable() {
                    @Override public void run() {
                        busy = -1;
                        refreshSide();
                    }
                });
            }

            private void change() {
                try {
                    int now = to.mode(which);
                    if (now < 0) throw new IOException("no such mode");
                    final boolean on = now == 0;
                    String what = (which == Speaker.NIGHT ? "Night Sound " : "Speech Enhancement ") + (on ? "on" : "off");
                    try {
                        Journal.add(what + ", with " + to.mode(which, on));
                    } catch (Local.Refused no) {
                        Journal.add(what + " refused: " + no.getMessage());
                        to.volume(); // it may be gone altogether
                        ui.post(new Runnable() {
                            @Override public void run() {
                                refusedAt = SystemClock.uptimeMillis();
                                refusedMode = which;
                                if (say) badge(which, true);
                            }
                        });
                        return;
                    }
                    ui.post(new Runnable() {
                        @Override public void run() {
                            modes[which] = on ? 1 : 0;
                            refusedAt = -REFUSED_MS;
                            if (say) badge(which, false);
                        }
                    });
                } catch (IOException | RuntimeException e) {
                    failed(e);
                }
            }
        });
    }

    @Override public void lost(final Speaker from) {
        Journal.add("Announcements stopped");
        net.postDelayed(new Runnable() { @Override public void run() { if (speaker == from) connect(); } }, 2000);
    }

    private void failed(Exception e) {
        Journal.add("Command failed: " + e);
        drop();
        reconnect();
    }

    @Override public void changed(final Speaker from, final int newVolume, final int newMuted, final int night, final int voice) {
        ui.post(new Runnable() {
            @Override public void run() {
                if (night >= 0 && modes[Speaker.NIGHT] >= 0) modes[Speaker.NIGHT] = night;
                if (voice >= 0 && modes[Speaker.VOICE] >= 0) modes[Speaker.VOICE] = voice;
                refreshSide();
                // While a key is held here, announcements lag behind the speaker's own answers.
                if (sending || held != 0 || SystemClock.uptimeMillis() - commandedAt < 500) return;
                boolean first = volume < 0, different = false, shown = false;
                if (newVolume >= 0 && newVolume != volume) { volume = newVolume; different = shown = true; }
                if (newMuted >= 0 && (newMuted == 1) != muted) { muted = newMuted == 1; different = true; shown |= showsMute(VolumeService.this); }
                if (!different || first) return;
                Journal.add("Changed elsewhere: " + volume + (muted ? ", muted" : ""));
                if (shown) show();
            }
        });
    }

    /** Shows the bar where it's set to be, or moves it there. */
    void show() {
        if (volume < 0) return;
        boolean ring = hasModes() && prefs(this).getBoolean("hint", true);
        if (!(view instanceof VolumeView) || (((VolumeView) view).ring() != null) != ring) removeView();
        try {
            if (view == null) {
                int style = Bar.style(this);
                boolean left = Spot.column(this) == 0;
                WindowManager.LayoutParams place = place(Bar.width(style, ring), Bar.height(style, ring));
                if (style == Bar.EDGE) { // always along a side
                    place.gravity = Gravity.TOP | (left ? Gravity.LEFT : Gravity.RIGHT);
                    place.height = WindowManager.LayoutParams.MATCH_PARENT;
                    place.x = place.y = 0;
                }
                add(new VolumeView(this, style, Bar.number(this), left, false, ring), place);
                refreshSide();
            }
        } catch (RuntimeException e) {
            Journal.add("Can't draw: " + e);
            return;
        }
        ((VolumeView) view).set(volume, muted && showsMute(this));
        appear();
    }

    /** Puts the panel at the bottom, in the middle, or right above a bar that is already there. */
    private void beside() {
        if (side != null) getSystemService(WindowManager.class).removeViewImmediate(side);
        side = null;
        PanelView v = new PanelView(this);
        boolean ring = ((VolumeView) view).ring() != null;
        float d = getResources().getDisplayMetrics().density;
        int style = Bar.style(this), column = Spot.column(this), row = Spot.row(this), y = 27, width = v.width();
        int screen = Math.round(getResources().getDisplayMetrics().widthPixels / d), tall = Math.round(getResources().getDisplayMetrics().heightPixels / d), bar = Bar.width(style, ring);
        int left = column == 0 ? 48 : column == 1 ? (screen - bar) / 2 : screen - 48 - bar;
        boolean meets = left < (screen + width) / 2 + 12 && left + bar > (screen - width) / 2 - 12;
        if (style != Bar.EDGE && meets && row == 2) y += Bar.height(style, ring) + 12;
        else if (style != Bar.EDGE && meets && row == 1) y = Math.max(8, Math.min(y, (tall - Bar.height(style, ring)) / 2 - PanelView.HEIGHT - 8)); // lower, under a tall one
        WindowManager.LayoutParams place = place(width, PanelView.HEIGHT);
        place.gravity = Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM;
        place.x = 0;
        place.y = Math.round(y * d);
        try {
            getSystemService(WindowManager.class).addView(v, place);
            side = v;
            refreshSide();
        } catch (RuntimeException e) {
            Journal.add("Can't draw: " + e);
        }
    }

    private void appear() {
        fading = false;
        view.animate().cancel();
        view.animate().alpha(1).setDuration(FADE_MS);
        if (side != null) {
            side.animate().cancel();
            side.animate().alpha(1).setDuration(FADE_MS);
        }
        ui.removeCallbacks(hide);
        ui.postDelayed(hide, panelOpen() ? PANEL_MS : SHOWN_MS);
    }

    /** Says that a sound mode changed, or didn't: with the bar's own round if it's there, or with one on its own. */
    private void badge(int mode, boolean refused) {
        if (view instanceof VolumeView && !fading && ((VolumeView) view).ring() != null) {
            ((VolumeView) view).ring().pulse(mode, refused);
            refreshSide();
            appear();
        } else badge(mode, refused, modes);
    }

    private void badge(int mode, boolean refused, int[] shown) {
        removeView();
        BadgeView v = new BadgeView(this);
        v.ring.set(shown);
        v.ring.pulse(mode, refused);
        WindowManager.LayoutParams place = place(BadgeView.SIZE, BadgeView.SIZE);
        place.gravity = BadgeView.gravity(this);
        if (BadgeView.spot(this) != BadgeView.BAR) {
            place.x = 0;
            place.y = Math.round(27 * getResources().getDisplayMetrics().density);
        }
        try {
            add(v, place);
        } catch (RuntimeException e) {
            Journal.add("Can't draw: " + e);
            return;
        }
        appear();
    }

    /** The badge as it would be, without changing anything. */
    void demo() { badge(Speaker.NIGHT, false, new int[] {1, 0}); }

    private WindowManager.LayoutParams place(int width, int height) {
        float d = getResources().getDisplayMetrics().density;
        WindowManager.LayoutParams place = new WindowManager.LayoutParams();
        place.width = Math.round(width * d);
        place.height = Math.round(height * d);
        place.format = PixelFormat.TRANSLUCENT;
        place.type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
        // Only to look at: the app below keeps the keys.
        place.flags = WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        place.setTitle(getString(R.string.app_name));
        place.gravity = Spot.gravity(this);
        if (Spot.column(this) != 1) place.x = Math.round(48 * d); // the edge that some TVs cut off
        if (Spot.row(this) != 1) place.y = Math.round(27 * d);
        return place;
    }

    private void add(View v, WindowManager.LayoutParams place) {
        v.setAlpha(0);
        getSystemService(WindowManager.class).addView(v, place);
        view = v;
    }

    /** Shows it again at its new place. */
    void moved() {
        removeView();
        show();
    }

    private void fadeOut() {
        if (view == null) return;
        final View leaving = view;
        fading = true;
        if (side != null) side.animate().alpha(0).setDuration(FADE_MS);
        view.animate().alpha(0).setDuration(FADE_MS).withEndAction(new Runnable() {
            @Override public void run() { if (view == leaving) removeView(); }
        });
    }

    private void removeView() {
        fading = false;
        if (side != null) {
            side.animate().cancel();
            getSystemService(WindowManager.class).removeViewImmediate(side);
            side = null;
        }
        if (view == null) return;
        View leaving = view;
        view = null;
        leaving.animate().cancel();
        getSystemService(WindowManager.class).removeViewImmediate(leaving);
    }

    @Override public void onDestroy() {
        Journal.add("Service stopped");
        running = null;
        ui.removeCallbacksAndMessages(null);
        removeView();
        if (thread != null) {
            unregisterReceiver(wake);
            net.removeCallbacksAndMessages(null);
            net.post(new Runnable() {
                @Override public void run() {
                    try {
                        if (events != null) events.close();
                        if (speaker != null) speaker.close();
                    } catch (IOException ignored) {
                        // It's going away anyway.
                    }
                    thread.quit();
                }
            });
        }
        super.onDestroy();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {}

    @Override public void onInterrupt() {}
}
