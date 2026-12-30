// SPDX-License-Identifier: MIT
package app.molette.tv.speaker;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Receives a speaker's own announcements, whatever changed the volume. With UPnP, the speaker connects to a small
 * server here each time something changes. With the local API, {@link LocalAnnouncements} does it instead.
 */
public final class Announcements implements Closeable {
    /** Called on a thread of its own. */
    public interface Listener {
        /** A value is -1 when the announcement doesn't mention it. */
        void changed(Speaker from, int volume, int muted, int night, int voice);

        /** Its announcements stopped. */
        void lost(Speaker from);
    }

    private static final int TIMEOUT_MS = 1500, MAX_BYTES = 262144;
    private static final Pattern CHANGE = Pattern.compile("<(Volume|Mute|NightMode|DialogLevel|SpeechEnhanceEnabled)\\s([^>]*)>");
    private static final Pattern VALUE = Pattern.compile("\\bval=\"(\\d{1,6})\"");

    private final ServerSocket server;
    private final Listener listener;
    private volatile UpnpSpeaker speaker; // the one that may connect here
    private volatile LocalAnnouncements local; // instead of all this, without UPnP
    private String id; // of the subscription

    public Announcements(Listener listener) throws IOException {
        this.listener = listener;
        server = new ServerSocket(0);
        Thread t = new Thread("speaker-events") {
            @Override public void run() { serve(); }
        };
        t.setDaemon(true);
        t.start();
    }

    /** Signs up, or renews if already signed up to this one. */
    public void subscribe(Speaker to) throws IOException {
        if (local != null && (local.speaker != to || local.ended)) {
            local.end();
            local = null;
        }
        if (to instanceof LocalSpeaker) {
            speaker = null;
            if (local == null) (local = new LocalAnnouncements((LocalSpeaker) to, listener)).start(); else local.ask();
            return;
        }
        if (speaker == null || !to.address.equals(speaker.address)) id = null;
        speaker = (UpnpSpeaker) to;
        if (speaker.events == null) throw new IOException("no announcements");
        if (id != null) {
            try {
                request(true);
                return;
            } catch (IOException expired) {
                id = null;
            }
        }
        request(false);
    }

    private void request(boolean renew) throws IOException {
        URL to = speaker.events;
        int port = to.getPort() == -1 ? 80 : to.getPort();
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(to.getHost(), port), TIMEOUT_MS);
            s.setSoTimeout(TIMEOUT_MS);
            String callback = "http://" + s.getLocalAddress().getHostAddress() + ":" + server.getLocalPort() + "/";
            String ask = "SUBSCRIBE " + to.getFile() + " HTTP/1.1\r\nHOST: " + to.getHost() + ":" + port + "\r\n"
                    + (renew ? "SID: " + id + "\r\n" : "CALLBACK: <" + callback + ">\r\nNT: upnp:event\r\n")
                    + "TIMEOUT: Second-300\r\nCONNECTION: close\r\n\r\n";
            s.getOutputStream().write(ask.getBytes("UTF-8"));
            String answer = Http.head(s.getInputStream());
            if (!answer.matches("(?s)HTTP/1\\.\\d 200.*")) throw new IOException("refused: " + answer.split("\r\n")[0]);
            String sid = Http.header(answer, "SID");
            if (sid != null) id = sid;
            if (id == null) throw new IOException("no SID");
        }
    }

    private void serve() {
        while (!server.isClosed()) {
            try (Socket s = server.accept()) {
                UpnpSpeaker from = speaker;
                if (from == null || !s.getInetAddress().getHostAddress().equals(from.control.getHost())) continue;
                s.setSoTimeout(TIMEOUT_MS);
                String said = body(s.getInputStream());
                s.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes("UTF-8"));
                tell(from, Upnp.unescape(said));
            } catch (IOException | RuntimeException next) {
                // One bad connection mustn't stop the others.
            }
        }
    }

    private static String body(InputStream in) throws IOException {
        String length = Http.header(Http.head(in), "CONTENT-LENGTH");
        byte[] body = new byte[length == null ? 0 : Math.max(0, Math.min(MAX_BYTES, Integer.parseInt(length)))];
        for (int at = 0, n; at < body.length; at += n) {
            n = in.read(body, at, body.length - at);
            if (n < 0) throw new IOException("cut short");
        }
        return new String(body, "UTF-8");
    }

    private void tell(UpnpSpeaker from, String said) {
        int volume = -1, muted = -1, night = -1, voice = -1;
        Matcher change = CHANGE.matcher(said);
        while (change.find()) {
            String about = change.group(2).toLowerCase(Locale.ROOT);
            Matcher number = VALUE.matcher(about);
            // Left, right and the subwoofer are announced too.
            if (about.contains("channel=") && !about.contains("channel=\"master\"") || !number.find()) continue;
            int value = Integer.parseInt(number.group(1));
            switch (change.group(1)) {
                case "Volume": volume = from.percent(value); break;
                case "Mute": muted = value; break;
                case "NightMode": night = Math.min(1, value); break;
                default: if (change.group(1).equals(from.modeName(Speaker.VOICE))) voice = Math.min(1, value);
            }
        }
        if (volume >= 0 || muted >= 0 || night >= 0 || voice >= 0) listener.changed(from, volume, muted, night, voice);
    }

    @Override public void close() throws IOException {
        if (local != null) local.end();
        server.close();
    }
}
