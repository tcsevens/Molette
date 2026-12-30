// SPDX-License-Identifier: MIT
package app.molette.tv.speaker;

import java.io.IOException;

/** A connection to one player's local API, opened when needed and again after it was closed. */
final class LocalLink {
    /** For the log. */
    static final String NAME = "local API";

    /** What the local API calls the sound modes, in the order of {@link Speaker#NIGHT} and {@link Speaker#VOICE}. */
    static final String[] MODES = {"nightMode", "enhanceDialog"};

    final String player; // its id
    private final String host;
    private Local open; // or null

    LocalLink(String host, String player, Local open) {
        this.host = host;
        this.player = player;
        this.open = open;
    }

    /** The player's id, in what the speaker says about itself. */
    static String player(String info) throws IOException {
        String id = Local.field(info, "playerId");
        if (id == null || !id.matches("\\w{1,60}")) throw new IOException("no player id");
        return id;
    }

    String call(String space, String command, String body) throws IOException {
        for (boolean again = false; ; again = true) {
            boolean fresh = open == null;
            try {
                if (fresh) open = new Local(host);
                return open.call(space, command, player, body);
            } catch (Local.Refused no) {
                throw no;
            } catch (IOException e) {
                close();
                // It closes idle connections. Nothing sent here does harm twice.
                if (fresh || again) throw e;
            }
        }
    }

    /** Whether a sound mode is on: 0 or 1, or -1 if it isn't in the answer. */
    int mode(int which) throws IOException { return Local.flag(call("homeTheater", "getOptions", "{}"), MODES[which]); }

    /** Turns a sound mode on or off, and fails unless the speaker then says that it changed. */
    void mode(int which, boolean on) throws IOException {
        call("homeTheater", "setOptions", "{\"" + MODES[which] + "\":" + on + "}");
        for (int tries = 0; tries < 3; tries++) {
            if (tries > 0) Speaker.pause();
            if (mode(which) == (on ? 1 : 0)) return;
        }
        throw new IOException("accepted, but didn't change");
    }

    void close() {
        try {
            if (open != null) open.close();
        } catch (IOException ignored) {
            // It's going away anyway.
        }
        open = null;
    }
}
