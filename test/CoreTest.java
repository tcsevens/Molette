// SPDX-License-Identifier: MIT
package io.github.tcsevens.molette;

import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.regex.*;

/** Runs everything that isn't Android against pretend speakers. */
public class CoreTest {
    static class Fake {
        final HttpServer h; final boolean sonos; final int max;
        int volume, mute, night, voice, renewals, signups; int limit = 100, loudest; volatile boolean off, plain, stubborn, ultra; int enhanced; volatile FakeLocal twin; volatile String callback; volatile boolean forget, noEvents;
        Fake(boolean sonos, int max, int volume) throws Exception {
            this.sonos = sonos; this.max = max; this.volume = volume;
            h = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            String control = sonos ? "/MediaRenderer/RenderingControl/Control" : "/rc/ctl", event = sonos ? "/MediaRenderer/RenderingControl/Event" : "/rc/evt";
            text("/xml/device_description.xml", "<modelName>Sonos Arc</modelName><roomName>Salon &amp; TV</roomName>");
            text("/desc.xml", "<friendlyName>Barre du salon</friendlyName><modelName>HW-X</modelName><service><serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType><controlURL>/av</controlURL></service>"
                + "<service>\n<serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType><SCPDURL>rc.xml</SCPDURL><controlURL>rc/ctl</controlURL><eventSubURL>/rc/evt</eventSubURL></service>");
            text("/evil.xml", "<service><serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType><controlURL>http://10.9.9.9/x</controlURL></service>");
            text("/rc.xml", "<stateVariable><name>Mute</name></stateVariable><stateVariable><name>Volume</name><dataType>ui2</dataType><allowedValueRange><minimum>0</minimum><maximum>" + max + "</maximum></allowedValueRange></stateVariable>");
            h.createContext(control, e -> {
                String b = new String(e.getRequestBody().readAllBytes()), r = "";
                if (off) { e.sendResponseHeaders(403, -1); e.close(); return; }
                if (twin != null) { night = twin.night ? 1 : 0; voice = twin.voice ? 1 : 0; }
                if (stubborn && b.contains("u:SetEQ")) { if (b.contains("NightMode")) { e.sendResponseHeaders(200, -1); e.close(); return; } byte[] x = "<s:Fault><errorCode>402</errorCode></s:Fault>".getBytes(); e.sendResponseHeaders(500, x.length); e.getResponseBody().write(x); e.close(); return; }
                if (ultra && b.contains("SpeechEnhanceEnabled")) { if (b.contains("u:SetEQ")) enhanced = b.contains("<DesiredValue>1<") ? 1 : 0; r = "<CurrentValue>" + enhanced + "</CurrentValue>"; e.sendResponseHeaders(200, r.length()); e.getResponseBody().write(r.getBytes()); e.close(); return; }
                if (ultra && b.contains("u:SetEQ") && b.contains("DialogLevel")) { e.sendResponseHeaders(200, -1); e.close(); return; }
                if (sonos && !plain && b.contains("VolumeScalingFactor")) {
                    Matcher to = Pattern.compile("<DesiredValue>(\\d+)<").matcher(b);
                    if (to.find()) { limit = Integer.parseInt(to.group(1)); loudest = Math.max(loudest, this.volume * limit); }
                    r = "<CurrentValue>" + limit + "</CurrentValue>"; e.sendResponseHeaders(200, r.length()); e.getResponseBody().write(r.getBytes()); e.close(); return;
                }
                boolean n = b.contains("<EQType>NightMode<"), eq = sonos && !plain && (n || b.contains("<EQType>DialogLevel<"));
                Matcher rel = Pattern.compile("<Adjustment>(-?\\d+)<").matcher(b), abs = Pattern.compile("<DesiredVolume>(\\d+)<").matcher(b);
                if (b.contains("u:GetVolume")) r = "<CurrentVolume>" + this.volume + "</CurrentVolume>";
                else if (b.contains("u:GetMute")) r = "<CurrentMute>" + mute + "</CurrentMute>";
                else if (b.contains("u:SetMute")) mute = b.contains("<DesiredMute>1<") ? 1 : 0;
                else if (sonos && rel.find()) { this.volume = Math.max(0, Math.min(100, this.volume + Integer.parseInt(rel.group(1)))); r = "<NewVolume>" + this.volume + "</NewVolume>"; }
                else if (eq && b.contains("u:GetEQ")) r = "<CurrentValue>" + (n ? night : voice) + "</CurrentValue>";
                else if (eq && b.contains("u:SetEQ")) { int to = b.contains("<DesiredValue>1<") ? 1 : 0; if (n) night = to; else voice = to; }
                else if (abs.find()) { this.volume = Integer.parseInt(abs.group(1)); loudest = Math.max(loudest, this.volume * limit); }
                else { e.sendResponseHeaders(500, -1); e.close(); return; }
                e.sendResponseHeaders(200, r.length() == 0 ? -1 : r.length()); e.getResponseBody().write(r.getBytes()); e.close();
            });
            h.createContext(event, e -> {
                boolean renew = e.getRequestHeaders().containsKey("SID");
                if (noEvents || renew && forget) { forget = false; e.sendResponseHeaders(412, -1); e.close(); return; }
                if (renew) renewals++; else { signups++; callback = e.getRequestHeaders().getFirst("CALLBACK").replaceAll("[<>]", ""); }
                e.getResponseHeaders().set("SID", "uuid:1"); e.sendResponseHeaders(200, -1); e.close();
            });
            h.start();
        }
        int port() { return h.getAddress().getPort(); }
        void text(String path, String s) { h.createContext(path, e -> { byte[] b = s.getBytes("UTF-8"); e.sendResponseHeaders(200, b.length); e.getResponseBody().write(b); e.close(); }); }
        void announce(String attributes) throws Exception {
            String x = "<LastChange>&lt;Event&gt;" + attributes.replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;") + "&lt;/Event&gt;</LastChange>";
            URI u = URI.create(callback);
            try (Socket s = new Socket(u.getHost(), u.getPort())) {
                s.getOutputStream().write(("NOTIFY / HTTP/1.1\r\nContent-Length: " + x.length() + "\r\n\r\n" + x).getBytes());
                check(new String(s.getInputStream().readAllBytes()).startsWith("HTTP/1.1 200"), "announcement acknowledged");
            }
        }
    }

    /** The local API, with a certificate like the real ones. */
    static class FakeLocal {
        final javax.net.ssl.SSLServerSocket server; final java.util.List<Socket> sockets = new CopyOnWriteArrayList<>();
        volatile int volume = 30, opened, limit = 100, loudest; volatile boolean noLimit; volatile boolean muted, night, voice, plain; volatile OutputStream subscriber; volatile int subscriptions;
        static void keytool(String... a) throws Exception {
            java.util.List<String> all = new java.util.ArrayList<>(java.util.Arrays.asList("keytool")); all.addAll(java.util.Arrays.asList(a)); all.addAll(java.util.Arrays.asList("-storepass", "secret"));
            Process p = new ProcessBuilder(all).redirectErrorStream(true).start(); String said = new String(p.getInputStream().readAllBytes()); if (p.waitFor() != 0) throw new IOException(said);
        }
        FakeLocal(String authority) throws Exception {
            File d = Files.createTempDirectory("keys").toFile(); String k = d + "/k.jks", q = d + "/q", c = d + "/c", r = d + "/r";
            keytool("-genkeypair", "-keystore", k, "-alias", "ca", "-keyalg", "RSA", "-ext", "bc:c", "-dname", "CN=" + authority + ", O=\"Sonos, Inc.\"");
            keytool("-genkeypair", "-keystore", k, "-alias", "me", "-keyalg", "RSA", "-dname", "CN=0011223344AA, OU=Sonos Devices, O=\"Sonos, Inc.\"");
            keytool("-certreq", "-keystore", k, "-alias", "me", "-file", q);
            keytool("-gencert", "-keystore", k, "-alias", "ca", "-infile", q, "-outfile", c);
            keytool("-importcert", "-noprompt", "-keystore", k, "-alias", "me", "-file", c);
            keytool("-delete", "-keystore", k, "-alias", "ca");
            java.security.KeyStore s = java.security.KeyStore.getInstance(new File(k), "secret".toCharArray());
            javax.net.ssl.KeyManagerFactory f = javax.net.ssl.KeyManagerFactory.getInstance("SunX509"); f.init(s, "secret".toCharArray());
            javax.net.ssl.SSLContext x = javax.net.ssl.SSLContext.getInstance("TLS"); x.init(f.getKeyManagers(), null, null);
            server = (javax.net.ssl.SSLServerSocket) x.getServerSocketFactory().createServerSocket(0);
            Thread t = new Thread(() -> { while (true) try { Socket n = server.accept(); Thread w = new Thread(() -> { try { serve(n); } catch (Exception gone) { } }); w.setDaemon(true); w.start(); } catch (IOException e) { return; } });
            t.setDaemon(true); t.start();
        }
        static void send(OutputStream o, String s) throws IOException {
            byte[] b = s.getBytes("UTF-8"); ByteArrayOutputStream f = new ByteArrayOutputStream(); f.write(0x81);
            if (b.length < 126) f.write(b.length); else { f.write(126); f.write(b.length >> 8); f.write(b.length); }
            f.write(b); synchronized (o) { o.write(f.toByteArray()); o.flush(); }
        }
        void say(String s) throws IOException { send(subscriber, s); }
        void waitForSubscriptions() throws Exception { for (int i = 0; i < 200 && subscriptions < 2; i++) Thread.sleep(10); check(subscriptions == 2, "subscribed to both"); subscriptions = 0; }
        void serve(Socket s) throws Exception {
            DataInputStream in = new DataInputStream(s.getInputStream()); OutputStream o = s.getOutputStream(); String head = Speaker.head(in);
            if (!head.contains("X-Sonos-Api-Key: ")) { s.close(); return; }
            if (head.startsWith("GET /api/v1/players/local/info ")) {
                byte[] b = "{\"device\":{\"id\":\"RINCON_1\",\"modelDisplayName\":\"Beam\",\"inputs\":[{\"id\":1,\"name\":\"HDMI_EARC\"}],\"name\":\"Salon \\u00e9 \\\"TV\\\"\",\"capabilities\":[\"PLAYBACK\",\"HT_PLAYBACK\"]},\"householdId\":\"H\",\"playerId\":\"RINCON_1\"}".getBytes("UTF-8");
                o.write(("HTTP/1.1 200 OK\r\nContent-Length: " + b.length + "\r\n\r\n").getBytes()); o.write(b); o.flush(); s.close(); return;
            }
            opened++; sockets.add(s); o.write("HTTP/1.1 101 Switching Protocols\r\n\r\n".getBytes()); o.write(new byte[]{(byte) 0x89, 1, 7}); o.flush(); // a ping too
            while (true) {
                int kind = in.readUnsignedByte() & 15, n = in.readUnsignedByte() & 127; if (n == 126) n = in.readUnsignedShort();
                byte[] m = new byte[4], b = new byte[n]; in.readFully(m); in.readFully(b); for (int i = 0; i < n; i++) b[i] ^= m[i & 3];
                if (kind != 1) continue;
                String q = new String(b, "UTF-8"), ok = "{\"success\":true,\"playerId\":\"RINCON_1\"}", is = null; boolean theater = q.contains("\"homeTheater:1\"");
                if (!q.contains("\"playerId\":\"RINCON_1\"") || theater && plain) { send(o, "[{\"success\":false},{\"errorCode\":\"ERROR_UNSUPPORTED_COMMAND\"}]"); continue; }
                Matcher v = Pattern.compile("\\{\"volume\":(\\d+)\\}").matcher(q);
                if (q.contains("\"subscribe\"")) { subscriber = o; subscriptions++; is = "{}"; }
                else if (q.contains("\"getVolume\"")) is = "{\"volume\":" + volume + ",\"muted\":" + muted + ",\"fixed\":false}";
                else if (q.contains("\"getOptions\"")) is = "{\"nightMode\":" + night + ",\"enhanceDialog\":" + voice + "}";
                else if (q.contains("\"setMute\"")) { muted = q.contains("\"muted\":true"); is = "{}"; }
                else if (q.contains("\"setVolume\"") && v.find()) { volume = Integer.parseInt(v.group(1)); loudest = Math.max(loudest, volume * limit); is = "{}"; }
                else if (q.contains("\"getPlayerSettings\"")) is = "{\"volumeScalingFactor\":" + (limit == 100 ? "1" : "" + limit / 100.0) + ",\"targetRoomName\":\"no\",\"roomName\":\"Salon \\u00e9 \\\"TV\\\"\"}";
                else if (q.contains("\"setPlayerSettings\"")) {
                    Matcher f = Pattern.compile("\\{\"volumeScalingFactor\":([0-9.]+)\\}").matcher(q);
                    if (noLimit || !f.find()) { send(o, "[{\"success\":false},{\"errorCode\":\"ERROR_NO_PERMISSION\"}]"); continue; }
                    limit = (int) Math.round(Double.parseDouble(f.group(1)) * 100); loudest = Math.max(loudest, volume * limit); is = "{}";
                }
                else if (q.contains("\"setOptions\"")) { if (q.contains("nightMode")) night = q.contains("\"nightMode\":true"); if (q.contains("enhanceDialog")) voice = q.contains("\"enhanceDialog\":true"); is = "{}"; }
                send(o, "[" + ok + "," + is + "]");
            }
        }
    }

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("ok  " + what);
    }
    static void fails(Callable<?> c, String what) { try { c.call(); } catch (IOException e) { check(true, what); return; } catch (Exception e) { throw new AssertionError(what, e); } check(false, what); }

    public static void main(String[] a) throws Exception {
        for (String s : new String[]{"192.168.1.50", "10.0.0.255"}) check(Speaker.isAddress(s), s);
        for (String s : new String[]{"", "192.168.1", "192.168.1.256", "1.2.3.4.", "1.2.3.4.5", "beam"}) check(!Speaker.isAddress(s), "refused: " + s);
        BlockingQueue<int[]> got = new LinkedBlockingQueue<>();
        Speaker.Events ev = new Speaker.Events(new Speaker.Listener() {
            public void changed(Speaker f, int v, int m, int n, int d) { got.add(new int[]{v, m, n, d}); }
            public void lost(Speaker f) { got.add(new int[]{-9}); }
        });

        check(Upnp.unescape("a &lt;b&gt; &quot;c&apos; &amp;lt; &x; & d").equals("a <b> \"c' &lt; &x; & d"), "entities, each once");
        check("Salon & TV".equals(Upnp.tag("<a><roomName> Salon &amp; TV </roomName></a>", "roomName")) && Upnp.tag("<b></b>", "b") == null && Upnp.tag("<b>1</b>", "c") == null, "text of a tag");
        try (DatagramSocket crowd = new DatagramSocket(0, InetAddress.getByName("127.0.0.1"))) {
            BlockingQueue<String> asked = new LinkedBlockingQueue<>();
            Thread t = new Thread(() -> {
                try {
                    while (true) {
                        DatagramPacket p = new DatagramPacket(new byte[2048], 2048); crowd.receive(p);
                        String ask = new String(p.getData(), 0, p.getLength()); asked.add(ask);
                        if (asked.size() == 1) continue; // the first one gets lost
                        String at = ask.contains(":ZonePlayer:") ? "SERVER: Linux UPnP/1.0 Sonos/90.0\r\nLOCATION: http://127.0.0.1:1400/x.xml" : "LOCATION: http://127.0.0.1:99/desc.xml";
                        for (String each : new String[]{at, "LOCATION: http://10.9.9.9:99/elsewhere.xml"}) { byte[] b = ("HTTP/1.1 200 OK\r\n" + each + "\r\n\r\n").getBytes(); crowd.send(new DatagramPacket(b, b.length, p.getSocketAddress())); }
                    }
                } catch (IOException closed) { }
            });
            t.setDaemon(true); t.start();
            InetSocketAddress real = Discovery.everyone; Discovery.everyone = new InetSocketAddress("127.0.0.1", crowd.getLocalPort());
            check(Discovery.ssdp(false, 900).equals(java.util.Arrays.asList("127.0.0.1")), "search: a Sonos is found though a call got lost");
            check(asked.size() == 3 && asked.peek().equals("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 1\r\nST: urn:schemas-upnp-org:device:ZonePlayer:1\r\n\r\n"), "search: three calls, well written");
            check(new java.util.HashSet<>(Discovery.ssdp(true, 900)).equals(new java.util.HashSet<>(java.util.Arrays.asList("127.0.0.1", "http://127.0.0.1:99/desc.xml"))), "search: other brands too, but no link to elsewhere");
            Discovery.everyone = real;
        }

        Fake arc = new Fake(true, 100, 30);
        Speaker.sonosPort = arc.port();
        Speaker s = Speaker.open("127.0.0.1");
        check(s.sonos && s.name.equals("Salon & TV · Arc") && s.model.equals("Sonos Arc"), "Sonos opened, any model");
        check("Le \"Salon\" {1}".equals(Local.field(Local.within("{\"x\":{\"name\":\"no\"},\"device\":{\"in\":[{\"name\":\"HDMI_EARC\",\"a\":{}}],\"name\":\"Le \\\"Salon\\\" {1}\"},\"name\":\"no\"}", "device"), "name")), "the room's own name, not an input's");
        check(Local.field(Local.within("{\"device\":{\"in\":[{\"name\":\"HDMI_EARC\"}]}}", "device"), "name") == null, "and none rather than an input's");
        check(s.volume() == 30 && s.adjust(2) == 32 && s.adjust(-4) == 28, "volume, up and down");
        check(s.adjust(-100) == 0 && s.adjust(45) == 45, "stops at 0");
        s.mute(true); check(s.muted(), "mute");
        ev.subscribe(s);
        arc.announce("<Volume channel=\"Master\" val=\"51\"/><Volume channel=\"LF\" val=\"100\"/><Mute channel=\"Master\" val=\"1\"/>");
        int[] g = got.poll(2, TimeUnit.SECONDS);
        check(g != null && g[0] == 51 && g[1] == 1, "outside change received, Master only");
        ev.subscribe(s); check(arc.renewals == 1 && arc.signups == 1, "renewed");
        arc.forget = true; ev.subscribe(s); check(arc.signups == 2, "signs up again when forgotten");
        try (Socket j = new Socket("127.0.0.1", URI.create(arc.callback).getPort())) { j.getOutputStream().write("junk\r\n\r\n".getBytes()); }
        arc.announce("<Volume channel=\"Master\" val=\"52\"/>"); g = got.poll(2, TimeUnit.SECONDS);
        check(g != null && g[0] == 52 && g[1] == -1, "survives junk");

        check(s.mode(Speaker.NIGHT) == 0 && s.mode(Speaker.VOICE) == 0, "both sound modes found");
        s.mode(Speaker.NIGHT, true); check(arc.night == 1 && arc.voice == 0 && s.mode(Speaker.NIGHT) == 1, "night sound on, alone");
        s.mode(Speaker.VOICE, true); s.mode(Speaker.NIGHT, false); check(arc.night == 0 && arc.voice == 1, "speech on, night sound off");
        arc.announce("<NightMode val=\"1\"/><DialogLevel val=\"0\"/>"); g = got.poll(2, TimeUnit.SECONDS);
        check(g != null && g[0] == -1 && g[2] == 1 && g[3] == 0, "sound modes announced");
        arc.plain = true; check(s.mode(Speaker.NIGHT) == -1, "a player without them says so");

        arc.off = true; fails(() -> Speaker.open("127.0.0.1"), "UPnP off and no local API: fails cleanly");
        FakeLocal beam = new FakeLocal("Sonos Device Authentication Root CA");
        Local.port = beam.server.getLocalPort();
        Speaker l = Speaker.open("127.0.0.1");
        check(l.withoutUpnp() && l.forTv() && l.name.equals("Salon é \"TV\" · Beam") && l.model.equals("Sonos Beam"), "UPnP off: opened with the local API");
        check(l.volume() == 30 && l.adjust(2) == 32 && l.adjust(-90) == 0 && l.adjust(40) == 40 && beam.volume == 40, "local volume, up and down");
        l.mute(true); check(l.muted() && beam.muted, "local mute"); l.mute(false); check(!l.muted(), "and back");
        check(l.mode(Speaker.NIGHT) == 0, "local sound modes found");
        l.mode(Speaker.NIGHT, true); check(beam.night && !beam.voice && l.mode(Speaker.NIGHT) == 1, "local night sound");
        l.mode(Speaker.VOICE, true); check(beam.voice, "local speech enhancement");
        beam.volume = 4; beam.loudest = 0; check(l.limit() == 100 && l.limit(5) == 80 && beam.limit == 5 && beam.volume == 80 && beam.loudest == 400, "local volume limit: 4 becomes 80, never louder");
        check(l.limit() == 5 && l.limit(25) == 16 && beam.limit == 25 && beam.loudest == 400, "a higher one turns down first");
        beam.noLimit = true; try { l.limit(100); check(false, "refused"); } catch (Local.Refused e) { check(beam.volume == 16 && beam.limit == 25 && e.getMessage().contains("NO_PERMISSION"), "refused locally: the volume is put back"); }
        beam.noLimit = false; check(l.limit(100) == 4 && beam.limit == 100, "and removed"); beam.volume = 40;
        check(beam.opened == 1, "one connection for all of them");
        for (Socket c : beam.sockets) c.close();
        check(l.volume() == 40, "opens it again after it was closed");
        beam.plain = true; check(l.mode(Speaker.NIGHT) == -1 && l.volume() == 40, "refused modes don't break the rest"); beam.plain = false;
        got.clear(); ev.subscribe(l);
        beam.waitForSubscriptions(); beam.say("[{\"type\":\"playerVolume\"},{\"_objectType\":\"playerVolume\",\"volume\":55,\"muted\":true,\"fixed\":false}]");
        g = got.poll(2, TimeUnit.SECONDS); check(g != null && g[0] == 55 && g[1] == 1 && g[2] == -1, "local volume change received");
        beam.say("[{\"type\":\"homeTheaterOptions\"},{\"nightMode\":false,\"enhanceDialog\":true}]");
        g = got.poll(2, TimeUnit.SECONDS); check(g != null && g[0] == -1 && g[2] == 0 && g[3] == 1, "local mode change received");
        int before = beam.opened; ev.subscribe(l); g = got.poll(2, TimeUnit.SECONDS); check(beam.opened == before && g != null && g[0] == 40, "renewing asks on the same connection");
        for (Socket c : beam.sockets) c.close();
        g = got.poll(2, TimeUnit.SECONDS); check(g != null && g[0] == -9, "a lost connection is reported");
        got.clear(); ev.subscribe(l); beam.waitForSubscriptions(); check(beam.opened == before + 1, "and replaced");
        FakeLocal fake = new FakeLocal("Somebody"); Local.port = fake.server.getLocalPort();
        fails(() -> Local.info("127.0.0.1"), "someone else's certificate refused");
        fails(() -> Local.info("8.8.8.8"), "nothing outside the home network");
        arc.off = false; got.clear();
        Speaker t = Speaker.open("127.0.0.1"); arc.plain = false;
        arc.volume = 4; arc.loudest = 0;
        check(t.limit() == 100 && t.limit(25) == 16 && arc.limit == 25 && arc.volume == 16 && arc.loudest == 400, "volume limit: 4 becomes 16, never louder");
        check(t.limit(50) == 8 && arc.limit == 50 && arc.loudest == 400, "a higher limit turns the volume down first");
        arc.volume = 80; check(t.limit(20) == 100 && arc.volume == 100, "above the limit it stops at 100"); check(t.limit(100) == 20, "and without a limit it's 20");
        check(Speaker.same(0, 100, 10) == 0 && Speaker.same(1, 10, 100) == 1, "silence stays silence, and a sound a sound");
        arc.volume = 40; arc.limit = 50; arc.stubborn = true;
        try { t.limit(100); check(false, "refused"); } catch (Local.Refused e) { check(arc.volume == 40 && arc.limit == 50 && e.getMessage().contains("402"), "a refused limit puts the volume back"); }
        arc.stubborn = false; arc.plain = true; check(t.limit() == -1, "no limit on a speaker without one"); arc.plain = false;
        arc.stubborn = true; Local.port = 1;
        try { t.mode(Speaker.NIGHT, true); check(false, "a mode that didn't change is an error"); } catch (Local.Refused e) { check(e.getMessage().contains("NightMode: accepted, but didn't change; local API: "), "a mode that didn't change is an error, with details"); }
        try { t.mode(Speaker.VOICE, arc.voice == 0); check(false, "refused"); } catch (Local.Refused e) { check(e.getMessage().contains("DialogLevel: SetEQ answered 500, error 402"), "a refusal keeps its code"); }
        Local.port = beam.server.getLocalPort(); beam.night = beam.voice = false; arc.twin = beam;
        check(t.mode(Speaker.NIGHT, true).equals("local API") && beam.night && t.mode(Speaker.NIGHT) == 1 && !t.withoutUpnp(), "UPnP does nothing: the local API takes over");
        check(t.mode(Speaker.VOICE, true).equals("local API") && beam.voice, "and for speech");
        arc.twin = null; arc.stubborn = false; arc.voice = 1; arc.ultra = true;
        check(t.mode(Speaker.VOICE, false).equals("SpeechEnhanceEnabled") && t.mode(Speaker.VOICE) == 0, "finds the newer name by itself");
        check(t.mode(Speaker.VOICE, true).equals("SpeechEnhanceEnabled") && arc.enhanced == 1 && t.mode(Speaker.VOICE) == 1, "and keeps it");
        arc.ultra = false; t.close();

        Fake other = new Fake(false, 50, 10);
        String base = "http://127.0.0.1:" + other.port();
        Speaker o = Speaker.open(base + "/desc.xml");
        check(!o.sonos && o.name.equals("Barre du salon") && o.volume() == 20, "other brand opened, 10 of 50 is 20 %");
        check(o.adjust(2) == 22 && other.volume == 11 && o.adjust(1) == 24, "a small step still moves");
        check(o.adjust(100) == 100 && other.volume == 50, "stops at its own maximum");
        ev.subscribe(o); other.announce("<Volume val=\"25\" Channel=\"Master\"/>"); g = got.poll(2, TimeUnit.SECONDS);
        check(g != null && g[0] == 50, "other brand's announcement scaled");
        fails(() -> Speaker.open(base + "/evil.xml"), "a description can't point elsewhere");
        other.noEvents = true; fails(() -> { ev.subscribe(o); return 0; }, "refused announcements are reported");
        arc.h.stop(0); fails(s::volume, "offline fails cleanly");

        File f = File.createTempFile("journal", ".txt");
        Journal.open(f);
        for (int i = 0; i < 1500; i++) Journal.add("ligne " + i);
        String log = Journal.all();
        check(log.split("\n").length == 400 && log.trim().endsWith("ligne 1499") && f.length() < 100000, "log keeps the last lines, file stays small");
        check(new String(Files.readAllBytes(f.toPath())).trim().endsWith("ligne 1499"), "log saved at once");
        LogServer w = new LogServer("a <b> é", "Titre", "Note", "Télécharger", "Copier", "Copié", "Choisi", "Envoyer", "Le souci :", "coupé");
        { String m = LogServerMail.of(w); check(m.startsWith("mailto:pochette.support@gmail.com?subject=Titre&body=") && java.net.URLDecoder.decode(m, "UTF-8").endsWith("Le souci :\r\n\r\n\r\n\r\na <b> é"), "email with the log in it"); }
        try (LogServer big = new LogServer("Molette 0.5 début" + String.join("", java.util.Collections.nCopies(3000, "\nligne é & \"x\" + 1")) + "\nfin", "T", "n", "g", "c", "d", "s", "m", "b", "coupé")) {
            String m = java.net.URLDecoder.decode(LogServerMail.of(big), "UTF-8"); check(m.contains("Molette 0.5 début") && m.contains("coupé") && m.endsWith("+ 1\r\nfin") && m.length() < 11000, "a long log is cut to its start and end"); }
        String page = new String(new URL(w.url).openStream().readAllBytes(), "UTF-8");
        check(page.contains("a &lt;b> é"), "log page, escaped: " + w.url.length() + " characters");
        check(new String(new URL(w.url + "/journal.txt").openStream().readAllBytes(), "UTF-8").equals("a <b> é"), "download");
        fails(() -> new URL(w.url.replaceAll("[^/]*$", "x")).openStream(), "wrong address refused");
        w.close();
        if (a.length > 0) for (String line : Files.readAllLines(Paths.get(a[0]))) {
            StringBuilder b = new StringBuilder();
            for (boolean[] r : QrCode.encode(line)) { for (boolean d : r) b.append(d ? '1' : '0'); b.append(' '); }
            Files.write(Paths.get(a[0] + ".qr"), (b + "\n").getBytes(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        }
        System.exit(0);
    }

    static class LogServerMail {
        static String of(LogServer w) throws Exception {
            Matcher m = Pattern.compile("href=\"(mailto:[^\"]+)\"").matcher(new String(new java.net.URL(w.url).openStream().readAllBytes(), "UTF-8"));
            if (!m.find()) throw new IOException("no email link");
            return m.group(1).replace("&amp;", "&");
        }
    }
}
