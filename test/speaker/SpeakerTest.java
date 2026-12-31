// SPDX-License-Identifier: MIT
package app.molette.tv.speaker;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.regex.*;

/** Runs everything that talks to a speaker against pretend ones. */
public class SpeakerTest {
    public static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("ok  " + what);
    }

    public static void fails(Callable<?> c, String what) {
        try {
            c.call();
        } catch (IOException e) {
            check(true, what);
            return;
        } catch (Exception e) {
            throw new AssertionError(what, e);
        }
        check(false, what);
    }

    public static void main(String[] a) throws Exception {
        for (String s : new String[] {"192.168.1.50", "10.0.0.255"})
            check(Speakers.isAddress(s), s);
        for (String s :
                new String[] {"", "192.168.1", "192.168.1.256", "1.2.3.4.", "1.2.3.4.5", "beam"})
            check(!Speakers.isAddress(s), "refused: " + s);
        BlockingQueue<int[]> got = new LinkedBlockingQueue<>();
        Announcements ev =
                new Announcements(
                        new Announcements.Listener() {
                            public void changed(Speaker f, int v, int m, int n, int d) {
                                got.add(new int[] {v, m, n, d});
                            }

                            public void lost(Speaker f) {
                                got.add(new int[] {-9});
                            }
                        });

        check(
                Upnp.unescape("a &lt;b&gt; &quot;c&apos; &amp;lt; &x; & d")
                        .equals("a <b> \"c' &lt; &x; & d"),
                "entities, each once");
        check(
                "Salon & TV"
                                .equals(
                                        Upnp.tag(
                                                "<a><roomName> Salon &amp; TV </roomName></a>",
                                                "roomName"))
                        && Upnp.tag("<b></b>", "b") == null
                        && Upnp.tag("<b>1</b>", "c") == null,
                "text of a tag");
        try (DatagramSocket crowd = new DatagramSocket(0, InetAddress.getByName("127.0.0.1"))) {
            BlockingQueue<String> asked = new LinkedBlockingQueue<>();
            Thread t =
                    new Thread(
                            () -> {
                                try {
                                    while (true) {
                                        DatagramPacket p = new DatagramPacket(new byte[2048], 2048);
                                        crowd.receive(p);
                                        String ask = new String(p.getData(), 0, p.getLength());
                                        asked.add(ask);
                                        if (asked.size() == 1) continue; // the first one gets lost
                                        String at =
                                                ask.contains(":ZonePlayer:")
                                                        ? "SERVER: Linux UPnP/1.0 Sonos/90.0\r\n"
                                                                + "LOCATION:"
                                                                + " http://127.0.0.1:1400/x.xml"
                                                        : "LOCATION: http://127.0.0.1:99/desc.xml";
                                        for (String each :
                                                new String[] {
                                                    at, "LOCATION: http://10.9.9.9:99/elsewhere.xml"
                                                }) {
                                            byte[] b =
                                                    ("HTTP/1.1 200 OK\r\n" + each + "\r\n\r\n")
                                                            .getBytes();
                                            crowd.send(
                                                    new DatagramPacket(
                                                            b, b.length, p.getSocketAddress()));
                                        }
                                    }
                                } catch (IOException closed) {
                                }
                            });
            t.setDaemon(true);
            t.start();
            InetSocketAddress real = Discovery.everyone;
            Discovery.everyone = new InetSocketAddress("127.0.0.1", crowd.getLocalPort());
            check(
                    Discovery.ssdp(false, 900).equals(java.util.Arrays.asList("127.0.0.1")),
                    "search: a Sonos is found though a call got lost");
            check(
                    asked.size() == 3
                            && asked.peek()
                                    .equals(
                                            "M-SEARCH * HTTP/1.1\r\n"
                                                + "HOST: 239.255.255.250:1900\r\n"
                                                + "MAN: \"ssdp:discover\"\r\n"
                                                + "MX: 1\r\n"
                                                + "ST: urn:schemas-upnp-org:device:ZonePlayer:1\r\n\r\n"),
                    "search: three calls, well written");
            check(
                    new java.util.HashSet<>(Discovery.ssdp(true, 900))
                            .equals(
                                    new java.util.HashSet<>(
                                            java.util.Arrays.asList(
                                                    "127.0.0.1", "http://127.0.0.1:99/desc.xml"))),
                    "search: other brands too, but no link to elsewhere");
            Discovery.everyone = real;
        }

        FakeUpnp arc = new FakeUpnp(true, 100, 30);
        Speakers.sonosPort = arc.port();
        Speaker s = Speakers.open("127.0.0.1");
        check(
                s.sonos && s.name.equals("Salon & TV · Arc") && s.model.equals("Sonos Arc"),
                "Sonos opened, any model");
        check(
                "Le \"Salon\" {1}"
                        .equals(
                                Local.field(
                                        Local.within(
                                                "{\"x\":{\"name\":\"no\"},\"device\":{\"in\":[{\"name\":\"HDMI_EARC\",\"a\":{}}],\"name\":\"Le"
                                                    + " \\\"Salon\\\" {1}\"},\"name\":\"no\"}",
                                                "device"),
                                        "name")),
                "the room's own name, not an input's");
        check(
                Local.field(
                                Local.within(
                                        "{\"device\":{\"in\":[{\"name\":\"HDMI_EARC\"}]}}",
                                        "device"),
                                "name")
                        == null,
                "and none rather than an input's");
        check(s.volume() == 30 && s.adjust(2) == 32 && s.adjust(-4) == 28, "volume, up and down");
        check(s.adjust(-100) == 0 && s.adjust(45) == 45, "stops at 0");
        s.mute(true);
        check(s.muted(), "mute");
        ev.subscribe(s);
        arc.announce(
                "<Volume channel=\"Master\" val=\"51\"/><Volume channel=\"LF\" val=\"100\"/><Mute"
                        + " channel=\"Master\" val=\"1\"/>");
        int[] g = got.poll(2, TimeUnit.SECONDS);
        check(g != null && g[0] == 51 && g[1] == 1, "outside change received, Master only");
        ev.subscribe(s);
        check(arc.renewals == 1 && arc.signups == 1, "renewed");
        arc.forget = true;
        ev.subscribe(s);
        check(arc.signups == 2, "signs up again when forgotten");
        try (Socket j = new Socket("127.0.0.1", URI.create(arc.callback).getPort())) {
            j.getOutputStream().write("junk\r\n\r\n".getBytes());
        }
        arc.announce("<Volume channel=\"Master\" val=\"52\"/>");
        g = got.poll(2, TimeUnit.SECONDS);
        check(g != null && g[0] == 52 && g[1] == -1, "survives junk");

        check(s.mode(Speaker.NIGHT) == 0 && s.mode(Speaker.VOICE) == 0, "both sound modes found");
        s.mode(Speaker.NIGHT, true);
        check(
                arc.night == 1 && arc.voice == 0 && s.mode(Speaker.NIGHT) == 1,
                "night sound on, alone");
        s.mode(Speaker.VOICE, true);
        s.mode(Speaker.NIGHT, false);
        check(arc.night == 0 && arc.voice == 1, "speech on, night sound off");
        arc.announce("<NightMode val=\"1\"/><DialogLevel val=\"0\"/>");
        g = got.poll(2, TimeUnit.SECONDS);
        check(g != null && g[0] == -1 && g[2] == 1 && g[3] == 0, "sound modes announced");
        String[] formats = {
            "0 null",
            "21 null",
            "33554454 null",
            "7 Dolby 2.0",
            "18 Dolby 5.1",
            "59 Dolby Atmos",
            "61 Dolby Atmos",
            "63 Dolby Atmos",
            "33554434 PCM 2.0",
            "84934658 PCM 5.1",
            "118489090 PCM 7.1",
            "84934713 Dolby 5.1",
            "84934714 Dolby Digital+ 5.1",
            "118489148 Dolby TrueHD 7.1",
            "84934718 Dolby PCM 5.1",
            "84934721 DTS 5.1",
            "99 null"
        };
        boolean right = true;
        for (String each : formats) {
            arc.format = Integer.parseInt(each.split(" ")[0]);
            right &= each.equals(arc.format + " " + Format.of(s.format()));
        }
        check(right, "every sound format");
        check(Format.of(2).isStereo() && !Format.of(33554488).isStereo(), "stereo");
        check(Format.of(59).equals(Format.of(61)), "Atmos is Atmos, however it's sent");

        int stereo = 33554434, dolby = 84934713, none = 33554454;
        check(watch(true, "" + dolby, 0, 5000).equals(""), "the first format isn't news");
        check(
                watch(true, "" + dolby, 0, 1000, "start", 5000).equals("Dolby 5.1 at 2500"),
                "a video with the same one");
        check(
                watch(false, "" + dolby, 0, 1000, "start", 5000).equals(""),
                "unless only changes are told");
        check(
                watch(
                                true,
                                "" + dolby,
                                0,
                                1000,
                                "stop",
                                500,
                                "" + stereo,
                                900,
                                "start",
                                300,
                                "" + dolby,
                                5000)
                        .equals("Dolby 5.1 at 3000"),
                "quick once it's back, and not the stereo in between");
        check(
                watch(false, "" + stereo, 0, 1000, "start", 700, "59", 5000)
                        .equals("Dolby Atmos at 2000"),
                "Atmos is told at once");
        check(
                watch(false, "" + dolby, 0, 1000, "start", 400, "" + stereo, 5000)
                        .equals("PCM 2.0 at 3000"),
                "stereo once it's sure");
        check(
                watch(true, "" + dolby, 0, 1000, "stop", 300, "" + stereo, 15000).equals(""),
                "nothing when a film is left");
        check(
                watch(true, "" + dolby, 0, 1000, "start", 100, "" + none, 9000, "" + dolby, 5000)
                        .equals("Dolby 5.1 at 10500"),
                "waits for the sound");
        check(
                watch(false, "" + stereo, 0, 4000, "63", 9000).startsWith("Dolby Atmos"),
                "without a video on the box");

        arc.plain = true;
        check(s.mode(Speaker.NIGHT) == -1, "a player without them says so");

        arc.off = true;
        fails(() -> Speakers.open("127.0.0.1"), "UPnP off and no local API: fails cleanly");
        FakeLocal beam = new FakeLocal("Sonos Device Authentication Root CA");
        Local.port = beam.server.getLocalPort();
        Speaker l = Speakers.open("127.0.0.1");
        check(
                l.withoutUpnp()
                        && l.forTv()
                        && l.name.equals("Salon é \"TV\" · Beam")
                        && l.model.equals("Sonos Beam"),
                "UPnP off: opened with the local API");
        check(
                l.volume() == 30
                        && l.adjust(2) == 32
                        && l.adjust(-90) == 0
                        && l.adjust(40) == 40
                        && beam.volume == 40,
                "local volume, up and down");
        l.mute(true);
        check(l.muted() && beam.muted, "local mute");
        l.mute(false);
        check(!l.muted(), "and back");
        check(l.mode(Speaker.NIGHT) == 0, "local sound modes found");
        check(l.format() == -1, "but not the sound format");
        l.mode(Speaker.NIGHT, true);
        check(beam.night && !beam.voice && l.mode(Speaker.NIGHT) == 1, "local night sound");
        l.mode(Speaker.VOICE, true);
        check(beam.voice, "local speech enhancement");
        beam.limit = 20;
        check(l.limit() == 20, "local volume limit read");
        try {
            l.limit(50);
            check(false, "refused");
        } catch (Local.Refused e) {
            check(
                    beam.volume == 40 && beam.limit == 20,
                    "but not set, and the volume isn't touched");
        }
        beam.limit = 100;
        check(Speakers.withUpnp(l) == null, "UPnP still off");
        check(beam.opened == 1, "one connection for all of them");
        for (Socket c : beam.sockets) c.close();
        check(l.volume() == 40, "opens it again after it was closed");
        arc.off = false;
        {
            Speaker u = Speakers.withUpnp(l);
            check(
                    u != null && !u.withoutUpnp() && u.volume() == arc.volume,
                    "UPnP on again: noticed");
        }
        arc.off = true;
        beam.plain = true;
        check(
                l.mode(Speaker.NIGHT) == -1 && l.volume() == 40,
                "refused modes don't break the rest");
        beam.plain = false;
        got.clear();
        ev.subscribe(l);
        beam.waitForSubscriptions();
        beam.say(
                "[{\"type\":\"playerVolume\"},{\"_objectType\":\"playerVolume\",\"volume\":55,\"muted\":true,\"fixed\":false}]");
        g = got.poll(2, TimeUnit.SECONDS);
        check(g != null && g[0] == 55 && g[1] == 1 && g[2] == -1, "local volume change received");
        beam.say(
                "[{\"type\":\"homeTheaterOptions\"},{\"nightMode\":false,\"enhanceDialog\":true}]");
        g = got.poll(2, TimeUnit.SECONDS);
        check(g != null && g[0] == -1 && g[2] == 0 && g[3] == 1, "local mode change received");
        int before = beam.opened;
        ev.subscribe(l);
        g = got.poll(2, TimeUnit.SECONDS);
        check(
                beam.opened == before && g != null && g[0] == 40,
                "renewing asks on the same connection");
        for (Socket c : beam.sockets) c.close();
        g = got.poll(2, TimeUnit.SECONDS);
        check(g != null && g[0] == -9, "a lost connection is reported");
        got.clear();
        ev.subscribe(l);
        beam.waitForSubscriptions();
        check(beam.opened == before + 1, "and replaced");
        FakeLocal fake = new FakeLocal("Somebody");
        Local.port = fake.server.getLocalPort();
        fails(() -> Local.info("127.0.0.1"), "someone else's certificate refused");
        fails(() -> Local.info("8.8.8.8"), "nothing outside the home network");
        arc.off = false;
        got.clear();
        Speaker t = Speakers.open("127.0.0.1");
        arc.plain = false;
        arc.volume = 4;
        arc.loudest = 0;
        check(
                t.limit() == 100
                        && t.limit(25) == 16
                        && arc.limit == 25
                        && arc.volume == 16
                        && arc.loudest == 400,
                "volume limit: 4 becomes 16, never louder");
        check(
                t.limit(50) == 8 && arc.limit == 50 && arc.loudest == 400,
                "a higher limit turns the volume down first");
        arc.volume = 80;
        check(t.limit(20) == 100 && arc.volume == 100, "above the limit it stops at 100");
        check(t.limit(100) == 20, "and without a limit it's 20");
        check(
                Speaker.same(0, 100, 10) == 0 && Speaker.same(1, 10, 100) == 1,
                "silence stays silence, and a sound a sound");
        arc.volume = 40;
        arc.limit = 50;
        arc.stubborn = true;
        try {
            t.limit(100);
            check(false, "refused");
        } catch (Local.Refused e) {
            check(
                    arc.volume == 40 && arc.limit == 50 && e.getMessage().contains("402"),
                    "a refused limit puts the volume back");
        }
        arc.stubborn = false;
        arc.plain = true;
        check(t.limit() == -1, "no limit on a speaker without one");
        arc.plain = false;
        arc.stubborn = true;
        Local.port = 1;
        try {
            t.mode(Speaker.NIGHT, true);
            check(false, "a mode that didn't change is an error");
        } catch (Local.Refused e) {
            check(
                    e.getMessage().contains("NightMode: accepted, but didn't change; local API: "),
                    "a mode that didn't change is an error, with details");
        }
        try {
            t.mode(Speaker.VOICE, arc.voice == 0);
            check(false, "refused");
        } catch (Local.Refused e) {
            check(
                    e.getMessage().contains("DialogLevel: SetEQ answered 500, error 402"),
                    "a refusal keeps its code");
        }
        Local.port = beam.server.getLocalPort();
        beam.night = beam.voice = false;
        arc.twin = beam;
        check(
                t.mode(Speaker.NIGHT, true).equals("local API")
                        && beam.night
                        && t.mode(Speaker.NIGHT) == 1
                        && !t.withoutUpnp(),
                "UPnP does nothing: the local API takes over");
        check(t.mode(Speaker.VOICE, true).equals("local API") && beam.voice, "and for speech");
        arc.twin = null;
        arc.stubborn = false;
        arc.voice = 1;
        arc.ultra = true;
        check(
                t.mode(Speaker.VOICE, false).equals("SpeechEnhanceEnabled")
                        && t.mode(Speaker.VOICE) == 0,
                "finds the newer name by itself");
        check(
                t.mode(Speaker.VOICE, true).equals("SpeechEnhanceEnabled")
                        && arc.enhanced == 1
                        && t.mode(Speaker.VOICE) == 1,
                "and keeps it");
        arc.ultra = false;
        t.close();

        FakeUpnp other = new FakeUpnp(false, 50, 10);
        String base = "http://127.0.0.1:" + other.port();
        Speaker o = Speakers.open(base + "/desc.xml");
        check(
                !o.sonos && o.name.equals("Barre du salon") && o.volume() == 20,
                "other brand opened, 10 of 50 is 20 %");
        check(
                o.adjust(2) == 22 && other.volume == 11 && o.adjust(1) == 24,
                "a small step still moves");
        check(o.adjust(100) == 100 && other.volume == 50, "stops at its own maximum");
        ev.subscribe(o);
        other.announce("<Volume val=\"25\" Channel=\"Master\"/>");
        g = got.poll(2, TimeUnit.SECONDS);
        check(g != null && g[0] == 50, "other brand's announcement scaled");
        fails(() -> Speakers.open(base + "/evil.xml"), "a description can't point elsewhere");
        other.noEvents = true;
        fails(
                () -> {
                    ev.subscribe(o);
                    return 0;
                },
                "refused announcements are reported");
        arc.h.stop(0);
        fails(s::volume, "offline fails cleanly");
        System.exit(0);
    }

    /**
     * Codes, start, stop, and how long each lasts: returns what's told, and when, looking every 250
     * ms.
     */
    private static String watch(boolean every, Object... steps) {
        FormatWatch w = new FormatWatch();
        StringBuilder all = new StringBuilder();
        long time = 0, until = 0;
        int code = 0;
        for (Object step : steps) {
            if (step.equals("start")) w.videoStarted(until);
            else if (step.equals("stop")) w.videoStopped(until);
            else if (step instanceof String) code = Integer.parseInt((String) step);
            else {
                until += (Integer) step;
                for (; time <= until; time += 250) {
                    w.look(code, time + 1);
                    if (w.tells(every, time + 1))
                        all.append(all.length() == 0 ? "" : ", ")
                                .append(w.format())
                                .append(" at ")
                                .append(time);
                }
            }
        }
        return all.toString();
    }
}
