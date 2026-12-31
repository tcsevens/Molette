// SPDX-License-Identifier: MIT
package app.molette.tv.speaker;

import java.io.IOException;

/**
 * A sound system on the home network. {@link Speakers} finds and opens them, {@link Announcements} says when they change.
 * There are two kinds: {@link UpnpSpeaker} and, for a Sonos whose UPnP is turned off, {@link LocalSpeaker}.
 * Every call waits for the speaker's answer, so none may be made on Android's main thread.
 * Apart from {@link Mdns}, nothing in this package needs Android, so it can be tested on a computer.
 */
public abstract class Speaker {
    /** The sound modes of a Sonos. */
    public static final int NIGHT = 0, VOICE = 1;

    /** What's saved to find it again: an IP address, or for another brand the URL of its description. */
    public final String address;
    public final boolean sonos;
    /** The room and model, for the screen, and the model alone, for the log. */
    public final String name, model;
    int input; // Sonos: 0 without a TV input

    Speaker(String address, boolean sonos, String name, String model) {
        this.address = address;
        this.sonos = sonos;
        this.name = name;
        this.model = model;
    }

    /** Whether a TV can be plugged into it, as far as it says. */
    public boolean forTv() { return input > 0; }

    /** Whether it's controlled with the local API, because UPnP doesn't answer. */
    public abstract boolean withoutUpnp();

    /** The volume, always from 0 to 100. */
    public abstract int volume() throws IOException;

    /** Changes the volume and returns the new one. */
    public abstract int adjust(int by) throws IOException;

    public abstract boolean muted() throws IOException;

    public abstract void mute(boolean on) throws IOException;

    /** Whether a sound mode is on: 0 or 1, or -1 if it doesn't have it. */
    public abstract int mode(int which);

    /** Turns a sound mode on or off, and returns the way that worked. Fails with every answer if none did. */
    public abstract String mode(int which, boolean on) throws IOException;

    /** Sonos: how loud 100 is, as a percentage of the most it can do. 100 without a limit, or -1 if it has none. */
    public abstract int limit();

    /** Sets the limit, and moves the volume so that it sounds the same, never louder in between. Returns the new volume. */
    public abstract int limit(int next) throws IOException;

    /** Sonos: the code of the sound that comes from the TV, for {@link Format#of}, or -1 if it can't tell. */
    public int format() throws IOException { return -1; }

    /** Lets go of any connection. It can still be used, and then connects again. */
    public abstract void close();

    /** The volume that sounds the same once the limit is another one. */
    public static int same(int volume, int limit, int next) {
        return volume <= 0 ? 0 : Math.max(1, Math.min(100, Math.round(volume * limit / (float) next)));
    }

    /** A limit as it was read, or -1 if it makes no sense. */
    static int checkedLimit(int read) { return read < 1 || read > 100 ? -1 : read; }

    /** Between two looks at whether something changed. */
    static void pause() throws IOException {
        try {
            Thread.sleep(200);
        } catch (InterruptedException e) {
            throw new IOException(e);
        }
    }
}
