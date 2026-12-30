// SPDX-License-Identifier: MIT
package app.molette.tv.speaker;

import static app.molette.tv.speaker.SpeakerTest.check;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.regex.*;

/** The local API, with a certificate like the real ones. */
final class FakeLocal {
    final javax.net.ssl.SSLServerSocket server;
    final java.util.List<Socket> sockets = new CopyOnWriteArrayList<>();
    volatile int volume = 30, opened, limit = 100, loudest;
    volatile boolean noLimit;
    volatile boolean muted, night, voice, plain;
    volatile OutputStream subscriber;
    volatile int subscriptions;

    static void keytool(String... a) throws Exception {
        java.util.List<String> all = new java.util.ArrayList<>(java.util.Arrays.asList("keytool"));
        all.addAll(java.util.Arrays.asList(a));
        all.addAll(java.util.Arrays.asList("-storepass", "secret"));
        Process p = new ProcessBuilder(all).redirectErrorStream(true).start();
        String said = new String(p.getInputStream().readAllBytes());
        if (p.waitFor() != 0) throw new IOException(said);
    }

    FakeLocal(String authority) throws Exception {
        File d = Files.createTempDirectory("keys").toFile();
        String k = d + "/k.jks", q = d + "/q", c = d + "/c", r = d + "/r";
        keytool(
                "-genkeypair",
                "-keystore",
                k,
                "-alias",
                "ca",
                "-keyalg",
                "RSA",
                "-ext",
                "bc:c",
                "-dname",
                "CN=" + authority + ", O=\"Sonos, Inc.\"");
        keytool(
                "-genkeypair",
                "-keystore",
                k,
                "-alias",
                "me",
                "-keyalg",
                "RSA",
                "-dname",
                "CN=0011223344AA, OU=Sonos Devices, O=\"Sonos, Inc.\"");
        keytool("-certreq", "-keystore", k, "-alias", "me", "-file", q);
        keytool("-gencert", "-keystore", k, "-alias", "ca", "-infile", q, "-outfile", c);
        keytool("-importcert", "-noprompt", "-keystore", k, "-alias", "me", "-file", c);
        keytool("-delete", "-keystore", k, "-alias", "ca");
        java.security.KeyStore s =
                java.security.KeyStore.getInstance(new File(k), "secret".toCharArray());
        javax.net.ssl.KeyManagerFactory f = javax.net.ssl.KeyManagerFactory.getInstance("SunX509");
        f.init(s, "secret".toCharArray());
        javax.net.ssl.SSLContext x = javax.net.ssl.SSLContext.getInstance("TLS");
        x.init(f.getKeyManagers(), null, null);
        server = (javax.net.ssl.SSLServerSocket) x.getServerSocketFactory().createServerSocket(0);
        Thread t =
                new Thread(
                        () -> {
                            while (true)
                                try {
                                    Socket n = server.accept();
                                    Thread w =
                                            new Thread(
                                                    () -> {
                                                        try {
                                                            serve(n);
                                                        } catch (Exception gone) {
                                                        }
                                                    });
                                    w.setDaemon(true);
                                    w.start();
                                } catch (IOException e) {
                                    return;
                                }
                        });
        t.setDaemon(true);
        t.start();
    }

    static void send(OutputStream o, String s) throws IOException {
        byte[] b = s.getBytes("UTF-8");
        ByteArrayOutputStream f = new ByteArrayOutputStream();
        f.write(0x81);
        if (b.length < 126) f.write(b.length);
        else {
            f.write(126);
            f.write(b.length >> 8);
            f.write(b.length);
        }
        f.write(b);
        synchronized (o) {
            o.write(f.toByteArray());
            o.flush();
        }
    }

    void say(String s) throws IOException {
        send(subscriber, s);
    }

    void waitForSubscriptions() throws Exception {
        for (int i = 0; i < 200 && subscriptions < 2; i++) Thread.sleep(10);
        check(subscriptions == 2, "subscribed to both");
        subscriptions = 0;
    }

    void serve(Socket s) throws Exception {
        DataInputStream in = new DataInputStream(s.getInputStream());
        OutputStream o = s.getOutputStream();
        String head = Http.head(in);
        if (!head.contains("X-Sonos-Api-Key: ")) {
            s.close();
            return;
        }
        if (head.startsWith("GET /api/v1/players/local/info ")) {
            byte[] b =
                    "{\"device\":{\"id\":\"RINCON_1\",\"modelDisplayName\":\"Beam\",\"inputs\":[{\"id\":1,\"name\":\"HDMI_EARC\"}],\"name\":\"Salon \\u00e9 \\\"TV\\\"\",\"capabilities\":[\"PLAYBACK\",\"HT_PLAYBACK\"]},\"householdId\":\"H\",\"playerId\":\"RINCON_1\"}"
                            .getBytes("UTF-8");
            o.write(("HTTP/1.1 200 OK\r\nContent-Length: " + b.length + "\r\n\r\n").getBytes());
            o.write(b);
            o.flush();
            s.close();
            return;
        }
        opened++;
        sockets.add(s);
        o.write("HTTP/1.1 101 Switching Protocols\r\n\r\n".getBytes());
        o.write(new byte[] {(byte) 0x89, 1, 7});
        o.flush(); // a ping too
        while (true) {
            int kind = in.readUnsignedByte() & 15, n = in.readUnsignedByte() & 127;
            if (n == 126) n = in.readUnsignedShort();
            byte[] m = new byte[4], b = new byte[n];
            in.readFully(m);
            in.readFully(b);
            for (int i = 0; i < n; i++) b[i] ^= m[i & 3];
            if (kind != 1) continue;
            String q = new String(b, "UTF-8"),
                    ok = "{\"success\":true,\"playerId\":\"RINCON_1\"}",
                    is = null;
            boolean theater = q.contains("\"homeTheater:1\"");
            if (!q.contains("\"playerId\":\"RINCON_1\"") || theater && plain) {
                send(o, "[{\"success\":false},{\"errorCode\":\"ERROR_UNSUPPORTED_COMMAND\"}]");
                continue;
            }
            Matcher v = Pattern.compile("\\{\"volume\":(\\d+)\\}").matcher(q);
            if (q.contains("\"subscribe\"")) {
                subscriber = o;
                subscriptions++;
                is = "{}";
            } else if (q.contains("\"getVolume\""))
                is = "{\"volume\":" + volume + ",\"muted\":" + muted + ",\"fixed\":false}";
            else if (q.contains("\"getOptions\""))
                is = "{\"nightMode\":" + night + ",\"enhanceDialog\":" + voice + "}";
            else if (q.contains("\"setMute\"")) {
                muted = q.contains("\"muted\":true");
                is = "{}";
            } else if (q.contains("\"setVolume\"") && v.find()) {
                volume = Integer.parseInt(v.group(1));
                loudest = Math.max(loudest, volume * limit);
                is = "{}";
            } else if (q.contains("\"getPlayerSettings\""))
                is =
                        "{\"volumeScalingFactor\":"
                                + (limit == 100 ? "1" : "" + limit / 100.0)
                                + ",\"targetRoomName\":\"no\",\"roomName\":\"Salon \\u00e9"
                                + " \\\"TV\\\"\"}";
            else if (q.contains("\"setPlayerSettings\"")) {
                Matcher f = Pattern.compile("\\{\"volumeScalingFactor\":([0-9.]+)\\}").matcher(q);
                if (noLimit || !f.find()) {
                    send(o, "[{\"success\":false},{\"errorCode\":\"ERROR_NO_PERMISSION\"}]");
                    continue;
                }
                limit = (int) Math.round(Double.parseDouble(f.group(1)) * 100);
                loudest = Math.max(loudest, volume * limit);
                is = "{}";
            } else if (q.contains("\"setOptions\"")) {
                if (q.contains("nightMode")) night = q.contains("\"nightMode\":true");
                if (q.contains("enhanceDialog")) voice = q.contains("\"enhanceDialog\":true");
                is = "{}";
            }
            send(o, "[" + ok + "," + is + "]");
        }
    }
}
