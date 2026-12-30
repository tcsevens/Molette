// SPDX-License-Identifier: MIT
package app.molette.tv.speaker;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A Sonos whose UPnP is turned off, controlled with its local API alone. */
final class LocalSpeaker extends Speaker {
    private static final Pattern LIMIT = Pattern.compile("\"volumeScalingFactor\"\\s*:\\s*(\\d(?:\\.\\d{1,9})?)");

    final LocalLink link;

    LocalSpeaker(String host, String name, String model, LocalLink link) {
        super(host, true, name, model);
        this.link = link;
    }

    @Override public boolean withoutUpnp() { return true; }

    @Override public int volume() throws IOException { return Local.number(state(), "volume"); }

    @Override public int adjust(int by) throws IOException {
        int to = Math.max(0, Math.min(100, volume() + by));
        link.call("playerVolume", "setVolume", "{\"volume\":" + to + "}");
        return to;
    }

    @Override public boolean muted() throws IOException { return Local.flag(state(), "muted") == 1; }

    @Override public void mute(boolean on) throws IOException { link.call("playerVolume", "setMute", "{\"muted\":" + on + "}"); }

    /** The volume and mute, in one answer. */
    private String state() throws IOException { return link.call("playerVolume", "getVolume", "{}"); }

    @Override public int mode(int which) {
        try {
            return link.mode(which);
        } catch (IOException no) {
            return -1;
        }
    }

    @Override public String mode(int which, boolean on) throws IOException {
        try {
            link.mode(which, on);
            return LocalLink.NAME;
        } catch (IOException e) {
            throw new Local.Refused(LocalLink.NAME + ": " + e.getMessage());
        }
    }

    @Override public int limit() {
        try {
            Matcher part = LIMIT.matcher(link.call("settings", "getPlayerSettings", "{}"));
            return part.find() ? checkedLimit(Math.round(Float.parseFloat(part.group(1)) * 100)) : -1;
        } catch (IOException no) {
            return -1;
        }
    }

    /** Tried in every known way on a Beam (Gen 2): the local API answers ERROR_NOT_AUTHORIZED. */
    @Override public int limit(int next) throws IOException { throw new Local.Refused("the local API may only read it"); }

    @Override public void close() { link.close(); }
}
