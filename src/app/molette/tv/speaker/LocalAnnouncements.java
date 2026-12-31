// SPDX-License-Identifier: MIT
package app.molette.tv.speaker;

import java.io.IOException;

/** A speaker's own announcements over the local API: a connection that stays open. */
final class LocalAnnouncements extends Thread {
    private static final int PATIENCE_MS = 300000; // longer than between two calls of ask()

    final LocalSpeaker speaker;
    private final Announcements.Listener listener;
    private final Local socket;
    volatile boolean ended;

    LocalAnnouncements(LocalSpeaker speaker, Announcements.Listener listener) throws IOException {
        super("speaker-watch");
        setDaemon(true);
        this.speaker = speaker;
        this.listener = listener;
        socket = new Local(speaker.address);
        socket.patience(PATIENCE_MS);
        socket.post("playerVolume", "subscribe", speaker.link.player, "{}");
        socket.post("homeTheater", "subscribe", speaker.link.player, "{}");
    }

    /** Gets an answer, so that a connection that's gone shows. */
    void ask() throws IOException { socket.post("playerVolume", "getVolume", speaker.link.player, "{}"); }

    void end() {
        ended = true;
        try {
            socket.close();
        } catch (IOException ignored) {
            // It's going away anyway.
        }
    }

    @Override public void run() {
        try {
            while (!ended) tell(socket.next());
        } catch (IOException e) {
            boolean lost = !ended;
            end(); // first, as the listener may subscribe again at once
            if (lost) listener.lost(speaker);
        }
    }

    private void tell(String said) {
        String number = Local.field(said, "volume");
        int volume = number == null || !number.matches("\\d{1,3}") ? -1 : Math.min(100, Integer.parseInt(number));
        int muted = Local.flag(said, "muted");
        int night = Local.flag(said, LocalLink.MODES[Speaker.NIGHT]), voice = Local.flag(said, LocalLink.MODES[Speaker.VOICE]);
        if (volume >= 0 || muted >= 0 || night >= 0 || voice >= 0) listener.changed(speaker, volume, muted, night, voice);
    }
}
