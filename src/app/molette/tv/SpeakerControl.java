// SPDX-License-Identifier: MIT
package app.molette.tv;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.os.SystemClock;
import app.molette.tv.speaker.Announcements;
import app.molette.tv.speaker.Format;
import app.molette.tv.speaker.Local;
import app.molette.tv.speaker.Speaker;
import app.molette.tv.speaker.Speakers;
import java.io.IOException;

/**
 * Keeps the speaker connected, knows its latest state, and sends it commands.
 *
 * <p>There are two threads. Everything is called, and every state is read, on the main one. The speaker itself is only
 * talked to on {@link #net}, which hands its answers back to the main thread.
 */
public final class SpeakerControl implements Announcements.Listener {
    /** What's on the screen. Called on the main thread. */
    public interface Display {
        void volumeChanged();

        /** A volume command was answered: up is 1, down is -1. It may have changed nothing, such as up at 100. */
        void pressed(int direction);

        void modesChanged();

        /** A sound mode is being changed. {@link #modeSettled} follows, whatever happens. */
        void modeChanging(int mode);

        /** The speaker did it or refused. Say: tell it on the screen, as it came from a button of its own. */
        void modeAnswered(int mode, boolean refused, boolean say);

        void modeSettled();

        void speakerLost();

        /** {@link #format} changed, or a video started. News: it's worth a notification. */
        void formatChanged(boolean news);
    }

    private static final int RENEW_MS = 120000, POLL_MS = 2000; // while connected, with and without announcements
    private static final int FORMAT_MS = 3000, SURE_MS = 800; // between two looks at the sound format, and to be sure of a new one
    /** After a video starts: before its format is sure, and for how long to wait for one. */
    private static final int SETTLE_MS = 2500, NO_SOUND_MS = 20000;
    private static final int AGAIN_MS = 8000; // between two notifications for the same format, unless another video started
    private static final int SOON_MS = 2000, RETRY_MS = 10000; // while not connected, at first and later
    private static final int PATIENCE_MS = 40000; // before offering help
    private static final int REFUSED_MS = 8000; // how long a refusal stays on the settings page
    private static final int ECHO_MS = 500; // an announcement this soon after a command is about that command
    private static final int MOST_PENDING = 8;

    private final Context context;
    private final Handler ui;
    private final Display display;
    private HandlerThread thread;
    private Handler net;

    private volatile Speaker speaker; // null while there's none to control
    private volatile long lostAt = SystemClock.uptimeMillis();

    // Net thread only.
    private Announcements announcements;
    private String silent; // the address of one that makes no announcements
    private String lastError; // the last one logged
    private int formatCode = -1, newCode = -1; // the sound format, and one seen only once. -1 before the first.
    private long videoStarted; // when, or 0 if its format was already told

    // Main thread only.
    private int volume = -1; // until it's known
    private boolean muted;
    private final int[] modes = {-1, -1}; // night sound and speech enhancement: 1, 0, or -1 without
    private int pending; // presses not sent yet
    private boolean sending, keyHeld;
    private long commandedAt = -10000, refusedAt = -REFUSED_MS;
    private boolean limiting, limitRefused;
    private Format format, lastFormat; // now, null without sound, and the last one that wasn't null
    private long toldAt;
    private volatile int limit = -1; // the volume limit: 100 without, or -1 if this speaker can't

    private final Runnable connect = new Runnable() {
        @Override public void run() { connect(); }
    };

    private final Runnable lookAtFormat = new Runnable() {
        @Override public void run() { lookAtFormat(); }
    };

    SpeakerControl(Context context, Handler ui, Display display) {
        this.context = context;
        this.ui = ui;
        this.display = display;
    }

    // State

    /** The one in use, or null. */
    public Speaker speaker() { return speaker; }

    public int volume() { return volume; }

    public boolean muted() { return muted; }

    /** Each sound mode: 1, 0, or -1 without. Not to be changed. */
    public int[] modes() { return modes; }

    public boolean hasModes() { return speaker != null && (modes[0] >= 0 || modes[1] >= 0); }

    /** Whether the speaker is known not to have this sound mode. */
    public boolean lacks(int mode) { return speaker != null && modes[mode] < 0; }

    /** The sound that comes from the TV, or null without any, or if the speaker can't tell. */
    public Format format() { return format; }

    /** The volume limit: 100 without, or -1 if this speaker can't. */
    public int limit() { return limit; }

    /** Whether a new limit is on its way. */
    public boolean limiting() { return limiting; }

    /** Whether the last limit was refused, until {@link #forgetRefusedLimit}. */
    public boolean limitRefused() { return limitRefused; }

    public void forgetRefusedLimit() { limitRefused = false; }

    /** Whether the speaker just refused a sound mode. */
    public boolean refused() { return SystemClock.uptimeMillis() - refusedAt < REFUSED_MS; }

    /** Whether the speaker has been looked for long enough to offer help. */
    public boolean late() { return speaker == null && SystemClock.uptimeMillis() - lostAt > PATIENCE_MS; }

    // Connection

    boolean started() { return thread != null; }

    void start() {
        thread = new HandlerThread("sonos");
        thread.start();
        net = new Handler(thread.getLooper());
    }

    void stop() {
        if (thread == null) return;
        net.removeCallbacksAndMessages(null);
        net.post(new Runnable() {
            @Override public void run() {
                try {
                    if (announcements != null) announcements.close();
                    if (speaker != null) speaker.close();
                } catch (IOException ignored) {
                    // It's going away anyway.
                }
                thread.quit();
            }
        });
    }

    /** Checks the connection now, rather than when its time comes. */
    public void reconnect() {
        if (net == null) return;
        net.removeCallbacks(connect);
        net.post(connect);
    }

    /** After another speaker was chosen. */
    public void choose() {
        drop();
        lostAt = SystemClock.uptimeMillis();
        reconnect();
    }

    private void failed(Exception e) {
        Journal.add("Command failed: " + e);
        drop();
        reconnect();
    }

    private void drop() {
        final Speaker old = speaker;
        speaker = null;
        limit = -1;
        if (old != null) {
            lostAt = SystemClock.uptimeMillis();
            net.post(new Runnable() { @Override public void run() { old.close(); } });
        }
        ui.post(new Runnable() { @Override public void run() { display.speakerLost(); } });
    }

    /** Net thread: finds the speaker, signs up to its announcements, and keeps doing so. */
    private void connect() {
        net.removeCallbacks(connect);
        long next;
        try {
            next = join(current());
            lastError = null;
        } catch (IOException | RuntimeException e) {
            drop(); // keys go back to the box until it answers
            String what = "Not connected: " + e;
            if (!what.equals(lastError)) Journal.add(what);
            lastError = what;
            next = late() ? RETRY_MS : SOON_MS;
        }
        net.postDelayed(connect, next);
    }

    /** The speaker to use: the same as before if nothing changed. */
    private Speaker current() throws IOException {
        Speaker now = speaker;
        String saved = Prefs.host(context);
        if (now == null || !saved.isEmpty() && !saved.equals(now.address)) {
            now = saved.isEmpty() ? Speakers.find() : Speakers.open(saved);
            if (now == null) throw new IOException("none found");
        }
        if (now == speaker && now.withoutUpnp()) {
            Speaker better = Speakers.withUpnp(now);
            if (better != null) {
                now.close();
                now = better;
            }
        }
        return now;
    }

    /** Reads the state of a speaker and signs up to its announcements. Returns when to do it again. */
    private long join(Speaker now) throws IOException {
        boolean other = speaker != now;
        final int volumeNow = now.volume();
        final boolean mutedNow = now.muted();
        final int night = now.mode(Speaker.NIGHT), voice = now.mode(Speaker.VOICE);
        limit = now.limit();
        ui.post(new Runnable() {
            @Override public void run() {
                modes[Speaker.NIGHT] = night;
                modes[Speaker.VOICE] = voice;
                display.modesChanged();
            }
        });
        if (other) {
            ui.post(new Runnable() {
                // Before signing up, so that the first announcement isn't taken for a change.
                @Override public void run() { volume = volumeNow; muted = mutedNow; }
            });
            Journal.add("Connected: " + now.model + ", " + now.address + ", volume " + volumeNow + ", night " + night
                    + ", voice " + voice + ", limit " + limit + (now.withoutUpnp() ? ", local API" : ""));
        }
        if (announcements == null) announcements = new Announcements(this);
        if (!now.address.equals(silent)) {
            try {
                announcements.subscribe(now);
            } catch (IOException e) {
                if (now.sonos) throw e;
                silent = now.address;
                Journal.add("No announcements from this one (" + e.getMessage() + "), reading the volume every 2 s");
            }
        }
        boolean polled = now.address.equals(silent);
        if (polled && !other) changed(now, volumeNow, mutedNow ? 1 : 0, -1, -1);
        speaker = now;
        if (other) formatCode = newCode = -1;
        net.removeCallbacks(lookAtFormat);
        net.post(lookAtFormat);
        return polled ? POLL_MS : RENEW_MS;
    }

    // Sound format

    /** An app started to play something, on the box. */
    void videoStarted() {
        net.post(new Runnable() {
            @Override public void run() {
                videoStarted = SystemClock.uptimeMillis();
                net.removeCallbacks(lookAtFormat);
                net.postDelayed(lookAtFormat, SURE_MS);
            }
        });
    }

    /** Net thread: asks for the format now, and again in a while. {@link #join} starts it. */
    private void lookAtFormat() {
        Speaker from = speaker;
        if (from == null) return;
        int next = FORMAT_MS;
        if (formatWanted()) {
            try {
                int code = from.format();
                if (code < 0) {
                    heardFormat(null, false, false);
                    return;
                }
                // A new one has to be seen twice: there can be others for a moment when a film starts.
                long playing = videoStarted == 0 ? 0 : SystemClock.uptimeMillis() - videoStarted;
                if (code != formatCode && code != newCode && formatCode >= 0) next = SURE_MS;
                else if (code != formatCode) {
                    Format now = Format.of(code);
                    Journal.add("Sound format: " + (now == null ? "none" : now) + ", code " + code);
                    heardFormat(now, formatCode >= 0, videoStarted != 0);
                    if (now != null && formatCode >= 0) videoStarted = 0;
                    formatCode = code;
                } else if (playing >= SETTLE_MS && Format.of(code) != null) {
                    heardFormat(Format.of(code), true, true);
                    videoStarted = 0;
                } else if (playing >= NO_SOUND_MS) videoStarted = 0;
                if (videoStarted != 0) next = SURE_MS;
                newCode = code;
            } catch (IOException | RuntimeException e) {
                // Whether it's still there is up to connect().
            }
        }
        net.postDelayed(lookAtFormat, next);
    }

    /** Not while the box sleeps, or if it's shown nowhere. */
    private boolean formatWanted() {
        return (Prefs.isOn(context, Prefs.FORMAT_NOTE) || Prefs.isOn(context, Prefs.FORMAT_IN_BAR))
                && context.getSystemService(PowerManager.class).isInteractive();
    }

    /** Tell: this isn't just the first look. Video: another one started, so the same format can be told again. */
    private void heardFormat(final Format now, final boolean tell, final boolean video) {
        ui.post(new Runnable() {
            @Override public void run() {
                long time = SystemClock.uptimeMillis();
                boolean again = Prefs.isOn(context, Prefs.FORMAT_EVERY) && (video || time - toldAt >= AGAIN_MS);
                boolean news = tell && now != null && (again || !now.equals(lastFormat));
                if (news) toldAt = time;
                format = now;
                if (now != null) lastFormat = now;
                display.formatChanged(news);
            }
        });
    }

    // Announcements, on a thread of their own

    @Override public void changed(Speaker from, final int newVolume, final int newMuted, final int night, final int voice) {
        ui.post(new Runnable() {
            @Override public void run() {
                if (night >= 0 && modes[Speaker.NIGHT] >= 0) modes[Speaker.NIGHT] = night;
                if (voice >= 0 && modes[Speaker.VOICE] >= 0) modes[Speaker.VOICE] = voice;
                display.modesChanged();
                heard(newVolume, newMuted);
            }
        });
    }

    private void heard(int newVolume, int newMuted) {
        // While a key is held here, announcements lag behind the speaker's own answers.
        if (sending || keyHeld || SystemClock.uptimeMillis() - commandedAt < ECHO_MS) return;
        boolean first = volume < 0;
        boolean volumeDiffers = newVolume >= 0 && newVolume != volume, muteDiffers = newMuted >= 0 && (newMuted == 1) != muted;
        if (volumeDiffers) volume = newVolume;
        if (muteDiffers) muted = newMuted == 1;
        if (first || !volumeDiffers && !muteDiffers) return;
        Journal.add("Changed elsewhere: " + volume + (muted ? ", muted" : ""));
        if (volumeDiffers || Prefs.showsMute(context)) display.volumeChanged();
    }

    @Override public void lost(final Speaker from) {
        Journal.add("Announcements stopped");
        net.postDelayed(new Runnable() { @Override public void run() { if (speaker == from) connect(); } }, SOON_MS);
    }

    // Volume

    /** One press, up (1) or down (-1). */
    public void step(int direction) { change(direction * Prefs.step(context)); }

    /** A key that has been held for this long: more and more, but never so much that it reaches the top before it can be let go. */
    public void stepHeld(int direction, long ms) {
        change(direction * Math.min(5, Prefs.step(context) * (1 + (int) (ms / 700))));
    }

    void keyHeld() { keyHeld = true; }

    void keyReleased() {
        if (keyHeld) pending = Math.max(-MOST_PENDING, Math.min(MOST_PENDING, pending)); // stop soon, even if it answers slowly
        keyHeld = false;
    }

    /** Presses made while the speaker is still answering are added up and sent together. */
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
                ui.post(new Runnable() { @Override public void run() { sent(now, by, unmute, asked); } });
            }
        });
    }

    /** Now is the new volume, or -1 if it failed. */
    private void sent(int now, int by, boolean unmuted, long asked) {
        sending = false;
        if (now < 0) {
            pending = 0;
            return;
        }
        commandedAt = SystemClock.uptimeMillis();
        if (commandedAt - asked > 400) Journal.add("Slow answer: " + (commandedAt - asked) + " ms");
        volume = now;
        if (unmuted) muted = false;
        display.volumeChanged();
        display.pressed(by > 0 ? 1 : -1);
        send(); // what was pressed meanwhile
    }

    public void toggleMute() {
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
                            if (Prefs.showsMute(context)) display.volumeChanged();
                        }
                    });
                } catch (IOException | RuntimeException e) {
                    failed(e);
                }
            }
        });
    }

    /** Sets how loud 100 is, on the speaker itself. */
    public void setLimit(final int next) {
        final Speaker to = speaker;
        if (to == null || limiting) return;
        limiting = true;
        limitRefused = false;
        net.post(new Runnable() {
            @Override public void run() {
                int result = -1;
                try {
                    result = to.limit(next);
                    limit = next;
                    Journal.add("Volume limit " + next + " %, volume " + result);
                } catch (IOException | RuntimeException e) {
                    Journal.add("Volume limit " + next + " % refused: " + e.getMessage());
                    limit = to.limit();
                }
                final int volumeNow = result;
                ui.post(new Runnable() {
                    @Override public void run() {
                        limiting = false;
                        limitRefused = volumeNow < 0;
                        if (limitRefused) return;
                        volume = volumeNow;
                        commandedAt = SystemClock.uptimeMillis(); // its announcement isn't news
                    }
                });
            }
        });
    }

    // Sound modes

    /** Turns night sound or speech enhancement on or off. Say: tell it on the screen. */
    public void toggleMode(final int which, final boolean say) {
        final Speaker to = speaker;
        if (to == null) return;
        display.modeChanging(which);
        net.post(new Runnable() {
            @Override public void run() {
                try {
                    toggleMode(to, which, say);
                } catch (IOException | RuntimeException e) {
                    failed(e);
                }
                ui.post(new Runnable() { @Override public void run() { display.modeSettled(); } });
            }
        });
    }

    private void toggleMode(Speaker to, final int which, final boolean say) throws IOException {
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
                    display.modeAnswered(which, true, say);
                }
            });
            return;
        }
        ui.post(new Runnable() {
            @Override public void run() {
                modes[which] = on ? 1 : 0;
                refusedAt = -REFUSED_MS;
                display.modeAnswered(which, false, say);
            }
        });
    }
}
