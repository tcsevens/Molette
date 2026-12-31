// SPDX-License-Identifier: MIT
package app.molette.tv.speaker;

import java.io.IOException;
import java.net.URL;

/** A Sonos, or experimentally any other brand, controlled with UPnP's RenderingControl. */
final class UpnpSpeaker extends Speaker {
    private static final String CHANNEL = "<Channel>Master</Channel>";
    private static final String LIMIT = "VolumeScalingFactor"; // Sonos's name for the volume limit

    final URL control, events; // no events: it makes no announcements
    private final String service;
    private final int max; // the top of its own scale

    /**
     * UPnP's names for each sound mode, the likeliest first. The one that works moves to the front.
     * On the Ultra models, DialogLevel is a strength that stays above 0 when it's off.
     */
    private final String[][] names = {{"NightMode"}, {"DialogLevel", "SpeechEnhanceEnabled"}};

    private LocalLink link; // only opened if UPnP can't change a sound mode

    UpnpSpeaker(String address, boolean sonos, String name, String model, URL control, URL events, String service, int max) {
        super(address, sonos, name, model);
        if (sonos && model.contains("Ultra")) names[VOICE] = new String[] {"SpeechEnhanceEnabled", "DialogLevel"};
        this.control = control;
        this.events = events;
        this.service = service;
        this.max = max;
    }

    /** What an announcement calls this sound mode. */
    String modeName(int which) { return names[which][0]; }

    @Override public boolean withoutUpnp() { return false; }

    @Override public int volume() throws IOException { return percent(raw()); }

    /** From its own scale to 0 to 100. */
    int percent(int raw) { return Math.max(0, Math.min(100, Math.round(raw * 100f / max))); }

    private int raw() throws IOException { return Upnp.number(call("GetVolume", CHANNEL), "CurrentVolume"); }

    private void raw(int to) throws IOException { call("SetVolume", CHANNEL + "<DesiredVolume>" + to + "</DesiredVolume>"); }

    @Override public int adjust(int by) throws IOException {
        if (sonos) return Upnp.number(call("SetRelativeVolume", CHANNEL + "<Adjustment>" + by + "</Adjustment>"), "NewVolume");
        int change = Math.round(by * max / 100f);
        if (change == 0) change = Integer.signum(by); // a short scale still has to move
        int to = Math.max(0, Math.min(max, raw() + change));
        raw(to);
        return percent(to);
    }

    @Override public boolean muted() throws IOException {
        String now = Upnp.tag(call("GetMute", CHANNEL), "CurrentMute");
        return "1".equals(now) || "true".equalsIgnoreCase(now);
    }

    @Override public void mute(boolean on) throws IOException {
        call("SetMute", CHANNEL + "<DesiredMute>" + (on ? 1 : 0) + "</DesiredMute>");
    }

    @Override public int mode(int which) {
        if (!sonos) return -1;
        try {
            return isOn(modeName(which)) ? 1 : 0;
        } catch (IOException no) {
            return -1;
        }
    }

    private boolean isOn(String mode) throws IOException { return setting(mode) > 0; }

    /** Tries every name, then the local API, until the speaker says that it changed. */
    @Override public String mode(int which, boolean on) throws IOException {
        StringBuilder answers = new StringBuilder();
        for (int i = 0; i < names[which].length; i++) {
            String name = names[which][i];
            try {
                if (i > 0) isOn(name); // not on every model
                setting(name, on ? 1 : 0);
                for (int tries = 0; tries < 3; tries++) {
                    if (tries > 0) pause();
                    if (isOn(name) != on) continue;
                    names[which][i] = names[which][0]; // the first to try from now on
                    names[which][0] = name;
                    return name;
                }
                answers.append(name).append(": accepted, but didn't change; ");
            } catch (IOException e) {
                answers.append(name).append(": ").append(e.getMessage()).append("; ");
            }
        }
        try {
            if (link == null) link = new LocalLink(address, LocalLink.player(Local.info(address)), null);
            link.mode(which, on);
            return LocalLink.NAME;
        } catch (IOException e) {
            throw new Local.Refused(answers.append(LocalLink.NAME).append(": ").append(e.getMessage()).toString());
        }
    }

    @Override public int limit() {
        if (!sonos) return -1;
        try {
            return checkedLimit(setting(LIMIT));
        } catch (IOException no) {
            return -1;
        }
    }

    @Override public int limit(int next) throws IOException {
        int now = limit(), volume = raw();
        if (now < 0) throw new Local.Refused("no volume limit");
        int to = same(volume, now, next);
        if (next > now) raw(to);
        try {
            setting(LIMIT, next);
            for (int tries = 0; limit() != next; tries++) {
                if (tries == 2) throw new IOException("accepted, but didn't change");
                pause();
            }
        } catch (IOException e) {
            if (next > now) raw(volume);
            throw new Local.Refused(LIMIT + ": " + e.getMessage());
        }
        if (next < now) raw(to);
        return to;
    }

    /** It isn't announced: it has to be asked again and again. */
    @Override public int format() throws IOException { return sonos ? input(control) : -1; }

    /** The code of what comes in from the TV: 0 without a TV input, or without anything in it. */
    static int input(URL control) throws IOException {
        String zone = Upnp.soap(new URL(control, "/DeviceProperties/Control"),
                "urn:schemas-upnp-org:service:DeviceProperties:1", "GetZoneInfo", "");
        return Upnp.number(zone, "HTAudioIn");
    }

    /** Reads one of a Sonos's sound settings, which it adds to UPnP's own under the name EQ. */
    private int setting(String name) throws IOException {
        return Upnp.number(call("GetEQ", "<EQType>" + name + "</EQType>"), "CurrentValue");
    }

    private void setting(String name, int to) throws IOException {
        call("SetEQ", "<EQType>" + name + "</EQType><DesiredValue>" + to + "</DesiredValue>");
    }

    private String call(String action, String arguments) throws IOException {
        return Upnp.soap(control, service, action, "<InstanceID>0</InstanceID>" + arguments);
    }

    @Override public void close() {
        if (link != null) link.close();
    }
}
