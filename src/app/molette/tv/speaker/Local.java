// SPDX-License-Identifier: MIT
package app.molette.tv.speaker;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * Sonos's own local API: JSON over a websocket, on port 1443. Used when UPnP is turned off in the Sonos app.
 * From Pochette, https://github.com/tcsevens/Pochette, by the same author.
 */
public final class Local implements Closeable {
    private static final String KEY = "5d5b8c4a-1b6e-4e1a-9c2f-0f6a3c9d7a10"; // has to be there, but isn't checked
    private static final int TIMEOUT_MS = 4000, MAX_BYTES = 262144;

    static int port = 1443; // changed by the test only
    private static SSLContext tls;

    private final SSLSocket socket;
    private final InputStream in;
    private final OutputStream out;

    /** Opens the websocket. */
    Local(String host) throws IOException {
        socket = connect(host);
        try {
            in = socket.getInputStream();
            out = socket.getOutputStream();
            ask(host, "/websocket/api", "Upgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: c29ub3Mtdm9sdW1lLWJhcg==\r\n"
                    + "Sec-WebSocket-Version: 13\r\nSec-WebSocket-Protocol: v1.api.smartspeaker.audio\r\n", out);
            String head = Http.head(in);
            if (!head.startsWith("HTTP/1.1 101")) throw new IOException("websocket refused: " + head.split("\r\n")[0]);
        } catch (IOException e) {
            socket.close();
            throw e;
        }
    }

    /** What the speaker says about itself: ids, room, model and abilities. */
    static String info(String host) throws IOException {
        try (SSLSocket s = connect(host)) {
            ask(host, "/api/v1/players/local/info", "Connection: close\r\n", s.getOutputStream());
            InputStream in = s.getInputStream();
            String head = Http.head(in);
            if (!head.matches("(?s)HTTP/1\\.\\d 200.*")) throw new IOException("local info: " + head.split("\r\n")[0]);
            String length = Http.header(head, "CONTENT-LENGTH");
            int left = length != null && length.matches("\\d{1,6}") ? Integer.parseInt(length) : MAX_BYTES;
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            byte[] b = new byte[2048];
            // Without a length it may come in chunks, whose sizes between the lines don't matter to field().
            for (int n; left > 0 && (n = in.read(b, 0, Math.min(left, b.length))) > 0; left -= n) body.write(b, 0, n);
            return body.toString("UTF-8");
        }
    }

    private static void ask(String host, String path, String more, OutputStream out) throws IOException {
        String head = "GET " + path + " HTTP/1.1\r\nHost: " + host + ":" + port + "\r\nX-Sonos-Api-Key: " + KEY + "\r\n" + more;
        out.write((head + "\r\n").getBytes("UTF-8"));
        out.flush();
    }

    private static SSLSocket connect(String host) throws IOException {
        InetAddress to = InetAddress.getByName(host);
        if (!to.isSiteLocalAddress() && !to.isLoopbackAddress()) throw new IOException("not on the home network");
        SSLSocket s;
        try {
            s = (SSLSocket) tls().getSocketFactory().createSocket();
        } catch (GeneralSecurityException e) {
            throw new IOException(e);
        }
        try {
            s.connect(new InetSocketAddress(to, port), 1500);
            s.setSoTimeout(TIMEOUT_MS);
            s.startHandshake();
            return s;
        } catch (IOException e) {
            s.close();
            throw e;
        }
    }

    /** Sends a command and returns the body of its reply. Only for a connection that subscribed to nothing. */
    synchronized String call(String space, String command, String player, String body) throws IOException {
        post(space, command, player, body);
        String reply = next();
        if (!"true".equals(field(reply, "success"))) throw new Refused(command + ": " + field(reply, "errorCode"));
        return reply;
    }

    /** The speaker answered, and said no. */
    public static final class Refused extends IOException {
        Refused(String why) { super(why); }
    }

    void post(String space, String command, String player, String body) throws IOException {
        String head = "{\"namespace\":\"" + space + ":1\",\"command\":\"" + command + "\",\"playerId\":\"" + player + "\"}";
        frame(1, ("[" + head + "," + body + "]").getBytes("UTF-8"));
    }

    void patience(int ms) throws IOException { socket.setSoTimeout(ms); }

    private void frame(int kind, byte[] data) throws IOException {
        ByteArrayOutputStream f = new ByteArrayOutputStream();
        f.write(0x80 | kind);
        if (data.length < 126) {
            f.write(0x80 | data.length);
        } else {
            f.write(0x80 | 126);
            f.write(data.length >> 8);
            f.write(data.length);
        }
        byte[] mask = new byte[4];
        new SecureRandom().nextBytes(mask);
        f.write(mask);
        for (int i = 0; i < data.length; i++) f.write(data[i] ^ mask[i & 3]);
        synchronized (out) { // the thread that reads answers pings
            out.write(f.toByteArray());
            out.flush();
        }
    }

    /** Waits for the next message. */
    String next() throws IOException {
        ByteArrayOutputStream message = new ByteArrayOutputStream();
        while (true) {
            byte[] h = read(2);
            long length = h[1] & 0x7F;
            if (length > 125) {
                byte[] more = read(length == 126 ? 2 : 8);
                length = 0;
                for (byte b : more) length = length << 8 | b & 255;
            }
            if (length < 0 || length + message.size() > MAX_BYTES) throw new IOException("message too long");
            byte[] mask = (h[1] & 0x80) != 0 ? read(4) : new byte[4], data = read((int) length);
            for (int i = 0; i < data.length; i++) data[i] ^= mask[i & 3];
            int kind = h[0] & 15;
            if (kind == 8) throw new IOException("closed by the speaker");
            if (kind == 9) frame(10, data);
            if (kind > 7) continue;
            message.write(data);
            if ((h[0] & 0x80) != 0) return message.toString("UTF-8");
        }
    }

    private byte[] read(int count) throws IOException {
        byte[] b = new byte[count];
        for (int at = 0, n; at < count; at += n) {
            n = in.read(b, at, count - at);
            if (n < 0) throw new IOException("cut short");
        }
        return b;
    }

    @Override public void close() throws IOException { socket.close(); }

    /** The object with that name, without the objects and lists inside it. */
    static String within(String json, String object) {
        Matcher m = Pattern.compile("\"" + object + "\"\\s*:\\s*\\{").matcher(json);
        if (!m.find()) return "";
        StringBuilder own = new StringBuilder();
        int depth = 1;
        boolean quoted = false;
        for (int i = m.end(); i < json.length() && depth > 0; i++) {
            char c = json.charAt(i);
            if (depth == 1) own.append(c);
            if (quoted && c == '\\') {
                if (depth == 1 && i + 1 < json.length()) own.append(json.charAt(i + 1));
                i++;
            } else if (c == '"') quoted = !quoted;
            else if (!quoted && (c == '{' || c == '[')) depth++;
            else if (!quoted && (c == '}' || c == ']')) depth--;
        }
        return own.toString();
    }

    /** The first value with that name, wherever it is, as text, or null. */
    static String field(String json, String name) {
        Matcher m = Pattern.compile("\"" + name + "\"\\s*:\\s*(?:\"((?:[^\"\\\\]|\\\\.){0,300})\"|(true|false|-?\\d{1,9}))").matcher(json);
        if (!m.find()) return null;
        if (m.group(1) == null) return m.group(2);
        Matcher e = Pattern.compile("\\\\(?:u([0-9a-fA-F]{4})|(.))").matcher(m.group(1));
        StringBuffer b = new StringBuffer();
        while (e.find()) {
            String is = e.group(1) != null ? String.valueOf((char) Integer.parseInt(e.group(1), 16))
                    : "nrtbf".contains(e.group(2)) ? " " : e.group(2);
            e.appendReplacement(b, Matcher.quoteReplacement(is));
        }
        return e.appendTail(b).toString();
    }

    /** The number with that name. */
    static int number(String json, String name) throws IOException {
        String s = field(json, name);
        if (s == null || !s.matches("\\d{1,6}")) throw new IOException("no " + name);
        return Integer.parseInt(s);
    }

    /** What's true or false with that name: 1 or 0, or -1 if it's missing. */
    static int flag(String json, String name) {
        String s = field(json, name);
        return s == null ? -1 : s.equals("true") ? 1 : 0;
    }

    private static synchronized SSLContext tls() throws GeneralSecurityException {
        if (tls == null) {
            SSLContext c = SSLContext.getInstance("TLS");
            c.init(null, new TrustManager[] {new Trust()}, null);
            tls = c;
        }
        return tls;
    }

    /** Speakers show a certificate from Sonos's own authority, which no system knows. Anything else is refused. */
    static final class Trust implements X509TrustManager {
        @Override public void checkClientTrusted(X509Certificate[] chain, String kind) throws CertificateException {
            throw new CertificateException("no clients here");
        }

        @Override public void checkServerTrusted(X509Certificate[] chain, String kind) throws CertificateException {
            if (chain == null || chain.length == 0) throw new CertificateException("no certificate");
            chain[0].checkValidity();
            String issuer = chain[0].getIssuerX500Principal().getName(), subject = chain[0].getSubjectX500Principal().getName();
            if (!part(issuer, "O").matches("Sonos,? Inc\\.?") || !part(issuer, "CN").startsWith("Sonos ")
                    || !part(subject, "O").matches("Sonos,? Inc\\.?")
                    || !part(subject, "OU").equals("Sonos Devices") || !part(subject, "CN").matches("[0-9A-Fa-f]{12}")) {
                throw new CertificateException("not a Sonos speaker: " + subject);
            }
        }

        /** A part of a name such as CN=001122334455,OU=Sonos Devices,O=Sonos\, Inc. */
        static String part(String name, String key) {
            Matcher m = Pattern.compile("(?:^|,)" + key + "=\"?((?:[^,\\\\\"]|\\\\.)*)").matcher(name);
            return m.find() ? m.group(1).replace("\\", "").trim() : "";
        }

        @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
    }
}
