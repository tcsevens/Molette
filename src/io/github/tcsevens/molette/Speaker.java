// SPDX-License-Identifier: MIT
package io.github.tcsevens.molette;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A sound system on the home network, controlled with UPnP's RenderingControl,
 * or with Sonos's local API when UPnP is turned off.
 * Sonos players are known by their IP address. Any other UPnP renderer is known by the address
 * of its description, and is experimental. Has no Android dependency, so it can be tested on a computer.
 */
final class Speaker {
    interface Listener {
        /** A value is -1 when the announcement doesn't mention it. */
        void changed(Speaker from, int volume, int muted, int night, int voice);

        /** Its announcements stopped. */
        void lost(Speaker from);
    }

    /** Finds the addresses of Sonos players when UPnP is turned off. */
    interface Finder { List<String> find(); }

    /** Sonos sound modes. */
    static final int NIGHT = 0, VOICE = 1;
    private static final String[] LOCAL_MODES = {"nightMode", "enhanceDialog"};

    // UPnP's names for each mode, the likeliest first. On the Ultra models, DialogLevel is a strength that stays above 0 when it's off.
    private final String[][] names = {{"NightMode"}, {"DialogLevel", "SpeechEnhanceEnabled"}};

    private static final String LIMIT = "VolumeScalingFactor";
    private static final int NOTHING_PLUGGED_IN = 21;
    private static final int TIMEOUT_MS = 1500, MAX_BYTES = 262144;
    private static final Pattern CHANGE = Pattern.compile("<(Volume|Mute|NightMode|DialogLevel|SpeechEnhanceEnabled)\\s([^>]*)>");
    private static final Pattern VALUE = Pattern.compile("\\bval=\"(\\d{1,6})\"");

    static int sonosPort = 1400; // changed by the test only
    static volatile Finder finder;

    /** What's saved to find it again: an IP address, or the URL of its description. */
    final String address;
    final boolean sonos;
    /** The room and model, for the screen, and the model alone, for the log. */
    final String name, model;
    private final URL control, events;
    private final String service;
    private final int max;
    private int input; // Sonos: 0 without a TV input
    private String player; // its id, if it's controlled with the local API
    private String aside; // the same id, when the local API only helps UPnP out
    private Local local; // opened when needed

    private Speaker(String address, boolean sonos, String name, String model, URL control, URL events, String service, int max) {
        if (sonos && ultra(model)) names[VOICE] = new String[] {"SpeechEnhanceEnabled", "DialogLevel"};
        this.address = address;
        this.sonos = sonos;
        this.name = name;
        this.model = model;
        this.control = control;
        this.events = events;
        this.service = service;
        this.max = max;
    }

    /** Whether a TV can be plugged into it, as far as it says. */
    boolean forTv() { return input > 0; }

    /** Opens the one that was saved. */
    static Speaker open(String address) throws IOException {
        return address.startsWith("http://") ? openOther(address) : openSonos(address);
    }

    private static Speaker openSonos(String host) throws IOException {
        try {
            Speaker s = openUpnp(host);
            s.raw(); // with UPnP turned off, the description may still be there
            return s;
        } catch (IOException off) {
            Speaker other;
            try {
                other = openLocal(host);
            } catch (IOException neither) {
                throw new IOException(off + ", then " + neither);
            }
            try { // it does more, and may only have been slow to wake up
                Speaker s = openUpnp(host);
                s.raw();
                other.close();
                return s;
            } catch (IOException still) {
                Journal.add("UPnP doesn't answer (" + still + "), using the local API");
                return other;
            }
        }
    }

    private static Speaker openLocal(String host) throws IOException {
        String about = Local.info(host), id = Local.field(about, "playerId"), room = null, model = Local.field(about, "modelDisplayName");
        if (id == null || !id.matches("\\w{1,60}")) throw new IOException("no player id");
        Local open = null;
        try {
            open = new Local(host);
            room = Local.field(open.call("settings", "getPlayerSettings", id, "{}"), "roomName");
        } catch (Local.Refused no) {
            // Not on every model. The name is elsewhere too.
        } catch (IOException e) {
            if (open != null) open.close();
            open = null;
        }
        if (room == null || room.isEmpty()) room = room(host, Local.within(about, "device"));
        if (model == null) model = "Sonos";
        if (model.startsWith("Sonos ")) model = model.substring(6);
        Speaker s = new Speaker(host, true, room == null ? model : room + " · " + model, "Sonos " + model, null, null, null, 100);
        s.player = id;
        s.local = open;
        s.input = about.contains("\"HT_PLAYBACK\"") ? 1 : 0;
        return s;
    }

    /** The room's name. The speaker's inputs have names too, such as HDMI_EARC. */
    private static String room(String host, String device) {
        String name = Local.field(device, "name");
        if (name != null && !name.isEmpty() && !name.matches("[A-Z0-9]+(_[A-Z0-9]+)+")) return name;
        try { // often still there with UPnP turned off
            return text(get(new URL("http", host, sonosPort, "/xml/device_description.xml")), "roomName");
        } catch (IOException none) {
            return null;
        }
    }

    private static boolean ultra(String model) { return model != null && model.contains("Ultra"); }

    /** Whether it's controlled with the local API, because UPnP doesn't answer. */
    boolean withoutUpnp() { return player != null; }

    private String local(String space, String command, String body) throws IOException {
        for (boolean again = false; ; again = true) {
            boolean fresh = local == null;
            try {
                if (fresh) local = new Local(address);
                return local.call(space, command, player != null ? player : aside, body);
            } catch (Local.Refused no) {
                throw no;
            } catch (IOException e) {
                close();
                // It closes idle connections. Nothing sent here does harm twice.
                if (fresh || again) throw e;
            }
        }
    }

    void close() {
        try {
            if (local != null) local.close();
        } catch (IOException ignored) {
            // It's going away anyway.
        }
        local = null;
    }

    private static Speaker openUpnp(String host) throws IOException {
        URL base = new URL("http", host, sonosPort, "/");
        String page = get(new URL(base, "/xml/device_description.xml"));
        String room = text(page, "roomName"), model = text(page, "modelName");
        if (room == null && model == null) throw new IOException("not a Sonos player");
        if (model == null) model = "Sonos";
        if (model.startsWith("Sonos ")) model = model.substring(6);
        return new Speaker(host, true, room == null ? model : room + " · " + model, "Sonos " + model,
                new URL(base, "/MediaRenderer/RenderingControl/Control"), new URL(base, "/MediaRenderer/RenderingControl/Event"),
                "urn:schemas-upnp-org:service:RenderingControl:1", 100);
    }

    private static Speaker openOther(String location) throws IOException {
        URL base = new URL(location);
        String page = get(base);
        Matcher m = Pattern.compile("<service>(.*?)</service>", Pattern.DOTALL).matcher(page);
        while (m.find()) {
            String type = text(m.group(1), "serviceType"), to = text(m.group(1), "controlURL");
            if (type == null || to == null || !type.contains(":RenderingControl:")) continue;
            URL control = own(base, to);
            String events = text(m.group(1), "eventSubURL"), details = text(m.group(1), "SCPDURL");
            String name = text(page, "friendlyName"), model = text(page, "modelName");
            if (model == null) model = "UPnP";
            int max = 100;
            if (details != null) {
                Matcher v = Pattern.compile("<name>\\s*Volume\\s*</name>(.*?)</stateVariable>", Pattern.DOTALL).matcher(get(own(base, details)));
                String most = v.find() ? text(v.group(1), "maximum") : null;
                if (most != null && most.matches("\\d{1,5}") && Integer.parseInt(most) > 0) max = Integer.parseInt(most);
            }
            return new Speaker(location, false, name == null ? model : name, model, control, events == null ? null : own(base, events), type, max);
        }
        throw new IOException("no volume control");
    }

    /** A link in a description, which has to stay on that device. */
    private static URL own(URL base, String link) throws IOException {
        URL url = new URL(base, link);
        if (!url.getProtocol().equals("http") || !url.getHost().equals(base.getHost())) throw new IOException("link to elsewhere");
        return url;
    }

    static boolean isAddress(String s) {
        return s.matches("((25[0-5]|2[0-4]\\d|1?\\d?\\d)(\\.(?!$)|$)){4}");
    }

    /** Everyone who answers: Sonos players for a TV first, then other Sonos, then other brands if wanted. */
    static List<Speaker> list(boolean others) {
        List<Speaker> playing = new ArrayList<>(), idle = new ArrayList<>(), rest = new ArrayList<>(), other = new ArrayList<>();
        for (String address : search(others)) {
            try {
                Speaker s = open(address);
                if (!s.sonos) {
                    other.add(s);
                    continue;
                }
                if (!s.withoutUpnp()) try {
                    s.input = number(s.soap(new URL(s.control, "/DeviceProperties/Control"),
                            "urn:schemas-upnp-org:service:DeviceProperties:1", "GetZoneInfo", ""), "HTAudioIn");
                } catch (IOException unknown) {
                    // It's still listed, just not as one for a TV.
                }
                (s.input == 0 ? rest : s.input == NOTHING_PLUGGED_IN ? idle : playing).add(s);
            } catch (IOException notOne) {
                // Not something with a volume.
            }
        }
        playing.addAll(idle);
        playing.addAll(rest);
        playing.addAll(other);
        return playing;
    }

    /** The Sonos player a TV is plugged into, or the only one there is, or null. Never another brand by itself. */
    static Speaker find() {
        List<Speaker> all = list(false);
        return !all.isEmpty() && (all.get(0).forTv() || all.size() == 1) ? all.get(0) : null;
    }

    private static Iterable<String> search(boolean others) {
        Map<String, String> found = new LinkedHashMap<>(); // by host, or by location
        try (DatagramSocket socket = new DatagramSocket()) {
            InetAddress group = InetAddress.getByName("239.255.255.250");
            for (int i = 0; i < 3; i++) {
                for (String what : others ? new String[] {"ZonePlayer", "MediaRenderer"} : new String[] {"ZonePlayer"}) {
                    byte[] ask = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 1\r\n"
                            + "ST: urn:schemas-upnp-org:device:" + what + ":1\r\n\r\n").getBytes("UTF-8");
                    socket.send(new DatagramPacket(ask, ask.length, group, 1900));
                }
            }
            byte[] buffer = new byte[2048];
            long end = System.nanoTime() + 2500000000L;
            for (long left; (left = (end - System.nanoTime()) / 1000000) > 0; ) {
                socket.setSoTimeout((int) left);
                DatagramPacket reply = new DatagramPacket(buffer, buffer.length);
                socket.receive(reply);
                String host = reply.getAddress().getHostAddress(), said = new String(buffer, 0, reply.getLength(), "UTF-8");
                String location = header(said, "LOCATION");
                if (said.contains("Sonos")) found.put(host, host);
                else if (others && location != null && location.startsWith("http://" + host + ":")) found.put(location, location);
            }
        } catch (IOException doneOrOffline) {
            // The time is up, or there's no network.
        }
        boolean sonos = false;
        for (String address : found.keySet()) sonos |= !address.startsWith("http");
        if (!sonos && finder != null) for (String host : finder.find()) found.put(host, host);
        return found.values();
    }

    // Volume, always from 0 to 100 here

    int volume() throws IOException { return percent(raw()); }

    private int raw() throws IOException {
        if (player != null) return whole(local("playerVolume", "getVolume", "{}"), "volume");
        return number(rendering("GetVolume", "<Channel>Master</Channel>"), "CurrentVolume");
    }

    private int percent(int raw) { return Math.max(0, Math.min(100, Math.round(raw * 100f / max))); }

    private static int whole(String json, String name) throws IOException {
        String s = Local.field(json, name);
        if (s == null || !s.matches("\\d{1,6}")) throw new IOException("no " + name);
        return Integer.parseInt(s);
    }

    /** Whether a sound mode is on: 0 or 1, or -1 if it doesn't have it. */
    int mode(int which) {
        if (!sonos) return -1;
        try {
            if (player != null) return flag(local("homeTheater", "getOptions", "{}"), LOCAL_MODES[which]);
            return eq(names[which][0]);
        } catch (IOException no) {
            return -1;
        }
    }

    private int eq(String name) throws IOException { return number(rendering("GetEQ", "<EQType>" + name + "</EQType>"), "CurrentValue") > 0 ? 1 : 0; }

    /**
     * Turns a sound mode on or off, by every way there is until the speaker says that it changed.
     * Returns the way that worked. Fails with what each of them answered.
     */
    String mode(int which, boolean on) throws IOException {
        StringBuilder answers = new StringBuilder();
        if (player == null) {
            for (int i = 0; i < names[which].length; i++) {
                String name = names[which][i];
                try {
                    if (i > 0) eq(name); // not on every model
                    rendering("SetEQ", "<EQType>" + name + "</EQType><DesiredValue>" + (on ? 1 : 0) + "</DesiredValue>");
                    for (int tries = 0; tries < 3; tries++) {
                        if (tries > 0) pause();
                        if (eq(name) != (on ? 1 : 0)) continue;
                        names[which][i] = names[which][0]; // the first to try from now on
                        names[which][0] = name;
                        return name;
                    }
                    answers.append(name).append(": accepted, but didn't change; ");
                } catch (IOException e) {
                    answers.append(name).append(": ").append(e.getMessage()).append("; ");
                }
            }
        }
        try {
            if (player == null && aside == null) {
                String id = Local.field(Local.info(address), "playerId");
                if (id == null || !id.matches("\\w{1,60}")) throw new IOException("no player id");
                aside = id;
            }
            local("homeTheater", "setOptions", "{\"" + LOCAL_MODES[which] + "\":" + on + "}");
            for (int tries = 0; tries < 3; tries++) {
                if (tries > 0) pause();
                if (flag(local("homeTheater", "getOptions", "{}"), LOCAL_MODES[which]) == (on ? 1 : 0)) return "local API";
            }
            answers.append("local API: accepted, but didn't change");
        } catch (IOException e) {
            answers.append("local API: ").append(e.getMessage());
        }
        throw new Local.Refused(answers.toString());
    }

    /** Sonos: how loud 100 is, as a percentage of the most it can do. 100 without a limit, or -1 if it can't be set. */
    int limit() {
        if (!sonos) return -1;
        try {
            if (player != null) {
                Matcher part = Pattern.compile("\"volumeScalingFactor\"\\s*:\\s*(\\d(?:\\.\\d{1,9})?)").matcher(local("settings", "getPlayerSettings", "{}"));
                int now = part.find() ? Math.round(Float.parseFloat(part.group(1)) * 100) : -1;
                return now < 1 || now > 100 ? -1 : now;
            }
            int now = number(rendering("GetEQ", "<EQType>" + LIMIT + "</EQType>"), "CurrentValue");
            return now < 1 || now > 100 ? -1 : now;
        } catch (IOException no) {
            return -1;
        }
    }

    /** The volume that sounds the same once the limit is another one. */
    static int same(int volume, int limit, int next) {
        return volume <= 0 ? 0 : Math.max(1, Math.min(100, Math.round(volume * limit / (float) next)));
    }

    /** Sets the limit, and moves the volume so that it sounds the same, never louder in between. Returns the new volume. */
    int limit(int next) throws IOException {
        int now = limit(), volume = raw();
        if (now < 0) throw new Local.Refused("no volume limit");
        int to = same(volume, now, next);
        if (next > now) volume(to);
        try {
            if (player != null) local("settings", "setPlayerSettings", "{\"volumeScalingFactor\":" + next / 100.0 + "}");
            else rendering("SetEQ", "<EQType>" + LIMIT + "</EQType><DesiredValue>" + next + "</DesiredValue>");
            for (int tries = 0; limit() != next; tries++) {
                if (tries == 2) throw new IOException("accepted, but didn't change");
                pause();
            }
        } catch (IOException e) {
            if (next > now) volume(volume);
            throw new Local.Refused(LIMIT + ": " + e.getMessage());
        }
        if (next < now) volume(to);
        return to;
    }

    private void volume(int to) throws IOException {
        if (player != null) local("playerVolume", "setVolume", "{\"volume\":" + to + "}");
        else rendering("SetVolume", "<Channel>Master</Channel><DesiredVolume>" + to + "</DesiredVolume>");
    }

    private static void pause() throws IOException {
        try {
            Thread.sleep(200);
        } catch (InterruptedException e) {
            throw new IOException(e);
        }
    }

    private static int flag(String json, String name) {
        String s = Local.field(json, name);
        return s == null ? -1 : s.equals("true") ? 1 : 0;
    }

    boolean muted() throws IOException {
        if (player != null) return flag(local("playerVolume", "getVolume", "{}"), "muted") == 1;
        String now = text(rendering("GetMute", "<Channel>Master</Channel>"), "CurrentMute");
        return "1".equals(now) || "true".equalsIgnoreCase(now);
    }

    void mute(boolean on) throws IOException {
        if (player != null) {
            local("playerVolume", "setMute", "{\"muted\":" + on + "}");
            return;
        }
        rendering("SetMute", "<Channel>Master</Channel><DesiredMute>" + (on ? 1 : 0) + "</DesiredMute>");
    }

    /** Changes the volume and returns the new one. */
    int adjust(int by) throws IOException {
        if (player != null) {
            int to = Math.max(0, Math.min(100, raw() + by));
            local("playerVolume", "setVolume", "{\"volume\":" + to + "}");
            return to;
        }
        if (sonos) {
            return number(rendering("SetRelativeVolume", "<Channel>Master</Channel><Adjustment>" + by + "</Adjustment>"), "NewVolume");
        }
        int change = Math.round(by * max / 100f);
        if (change == 0) change = Integer.signum(by); // a short scale still has to move
        int to = Math.max(0, Math.min(max, raw() + change));
        rendering("SetVolume", "<Channel>Master</Channel><DesiredVolume>" + to + "</DesiredVolume>");
        return percent(to);
    }

    private String rendering(String action, String arguments) throws IOException {
        return soap(control, service, action, "<InstanceID>0</InstanceID>" + arguments);
    }

    private String soap(URL to, String type, String action, String arguments) throws IOException {
        byte[] body = ("<?xml version=\"1.0\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\""
                + " s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:" + action
                + " xmlns:u=\"" + type + "\">" + arguments + "</u:" + action + "></s:Body></s:Envelope>").getBytes("UTF-8");
        HttpURLConnection c = connection(to);
        try {
            c.setDoOutput(true);
            // Never let the platform silently send a relative change twice.
            c.setFixedLengthStreamingMode(body.length);
            c.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"");
            c.setRequestProperty("SOAPACTION", "\"" + type + "#" + action + "\"");
            c.getOutputStream().write(body);
            if (c.getResponseCode() != 200) {
                String why = c.getErrorStream() == null ? null : text(read(c.getErrorStream()), "errorCode");
                throw new IOException(action + " answered " + c.getResponseCode() + (why == null ? "" : ", error " + why));
            }
            return read(c.getInputStream());
        } finally {
            c.disconnect();
        }
    }

    private static String get(URL from) throws IOException {
        HttpURLConnection c = connection(from);
        try {
            return read(c.getInputStream());
        } finally {
            c.disconnect();
        }
    }

    private static HttpURLConnection connection(URL to) throws IOException {
        HttpURLConnection c = (HttpURLConnection) to.openConnection();
        c.setConnectTimeout(TIMEOUT_MS);
        c.setReadTimeout(TIMEOUT_MS);
        c.setInstanceFollowRedirects(false);
        return c;
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[2048];
        for (int n; (n = in.read(b)) > 0 && out.size() < MAX_BYTES; ) out.write(b, 0, n);
        return out.toString("UTF-8");
    }

    private static int number(String xml, String tag) throws IOException {
        String s = text(xml, tag);
        if (s == null || !s.matches("\\d{1,6}")) throw new IOException("no " + tag);
        return Integer.parseInt(s);
    }

    private static String text(String xml, String tag) {
        Matcher m = Pattern.compile("<" + tag + ">\\s*([^<]{1,300}?)\\s*</" + tag + ">").matcher(xml);
        return m.find() ? plain(m.group(1)) : null;
    }

    private static String plain(String xml) {
        return xml.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")
                .replace("&amp;", "&");
    }

    static String header(String head, String name) {
        for (String line : head.split("\r\n")) {
            int colon = line.indexOf(':');
            if (colon > 0 && line.substring(0, colon).trim().equalsIgnoreCase(name)) return line.substring(colon + 1).trim();
        }
        return null;
    }

    /** Reads up to the empty line that ends an HTTP header. */
    static String head(InputStream in) throws IOException {
        StringBuilder b = new StringBuilder();
        for (int c; (c = in.read()) >= 0 && b.length() < 8192; ) {
            b.append((char) c);
            if (c == '\n' && b.length() > 3 && b.substring(b.length() - 4).equals("\r\n\r\n")) return b.toString();
        }
        throw new IOException("no header");
    }

    /** Receives a speaker's own announcements, whatever changed the volume. */
    static final class Events implements Closeable {
        private final ServerSocket server;
        private final Listener listener;
        private volatile Speaker speaker;
        private volatile Watch watch; // instead of all this, for the local API
        private String id;

        Events(Listener listener) throws IOException {
            this.listener = listener;
            server = new ServerSocket(0);
            Thread t = new Thread("speaker-events") {
                @Override public void run() { serve(); }
            };
            t.setDaemon(true);
            t.start();
        }

        /** Signs up, or renews if already signed up to this one. */
        void subscribe(Speaker to) throws IOException {
            if (speaker == null || !to.address.equals(speaker.address)) id = null;
            speaker = to;
            if (watch != null && (watch.speaker != to || watch.ended)) {
                watch.end();
                watch = null;
            }
            if (to.withoutUpnp()) {
                id = null;
                if (watch == null) (watch = new Watch(to, listener)).start(); else watch.ask();
                return;
            }
            if (to.events == null) throw new IOException("no announcements");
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
                String ask = "SUBSCRIBE " + to.getFile() + " HTTP/1.1\r\nHOST: " + to.getHost() + ":" + port + "\r\n"
                        + (renew ? "SID: " + id + "\r\n" : "CALLBACK: <http://" + s.getLocalAddress().getHostAddress()
                        + ":" + server.getLocalPort() + "/>\r\nNT: upnp:event\r\n")
                        + "TIMEOUT: Second-300\r\nCONNECTION: close\r\n\r\n";
                s.getOutputStream().write(ask.getBytes("UTF-8"));
                String answer = head(s.getInputStream());
                if (!answer.matches("(?s)HTTP/1\\.\\d 200.*")) throw new IOException("refused: " + answer.split("\r\n")[0]);
                String sid = header(answer, "SID");
                if (sid != null) id = sid;
                if (id == null) throw new IOException("no SID");
            }
        }

        private void serve() {
            while (!server.isClosed()) {
                try (Socket s = server.accept()) {
                    Speaker from = speaker;
                    if (from == null || from.control == null || !s.getInetAddress().getHostAddress().equals(from.control.getHost())) continue;
                    s.setSoTimeout(TIMEOUT_MS);
                    InputStream in = s.getInputStream();
                    String length = header(head(in), "CONTENT-LENGTH");
                    byte[] body = new byte[length == null ? 0 : Math.max(0, Math.min(MAX_BYTES, Integer.parseInt(length)))];
                    for (int at = 0, n; at < body.length; at += n) {
                        n = in.read(body, at, body.length - at);
                        if (n < 0) throw new IOException("cut short");
                    }
                    s.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes("UTF-8"));
                    int volume = -1, muted = -1, night = -1, voice = -1;
                    Matcher m = CHANGE.matcher(plain(new String(body, "UTF-8")));
                    while (m.find()) {
                        String about = m.group(2).toLowerCase(java.util.Locale.ROOT);
                        Matcher v = VALUE.matcher(about);
                        if (about.contains("channel=") && !about.contains("channel=\"master\"") || !v.find()) continue;
                        int value = Integer.parseInt(v.group(1));
                        switch (m.group(1)) {
                            case "Volume": volume = from.percent(value); break;
                            case "Mute": muted = value; break;
                            case "NightMode": night = Math.min(1, value); break;
                            default: if (m.group(1).equals(from.names[VOICE][0])) voice = Math.min(1, value);
                        }
                    }
                    if (volume >= 0 || muted >= 0 || night >= 0 || voice >= 0) listener.changed(from, volume, muted, night, voice);
                } catch (IOException | RuntimeException next) {
                    // One bad connection mustn't stop the others.
                }
            }
        }

        @Override public void close() throws IOException {
            if (watch != null) watch.end();
            server.close();
        }
    }

    /** The same announcements, from the local API: a connection that stays open. */
    private static final class Watch extends Thread {
        final Speaker speaker;
        private final Listener listener;
        private final Local socket;
        volatile boolean ended;

        Watch(Speaker speaker, Listener listener) throws IOException {
            super("speaker-watch");
            setDaemon(true);
            this.speaker = speaker;
            this.listener = listener;
            socket = new Local(speaker.address);
            socket.patience(300000); // longer than between two calls of ask()
            socket.post("playerVolume", "subscribe", speaker.player, "{}");
            socket.post("homeTheater", "subscribe", speaker.player, "{}");
        }

        /** Gets an answer, so that a connection that's gone shows. */
        void ask() throws IOException { socket.post("playerVolume", "getVolume", speaker.player, "{}"); }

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
                while (!ended) {
                    String said = socket.next(), volume = Local.field(said, "volume");
                    int muted = flag(said, "muted"), night = flag(said, LOCAL_MODES[NIGHT]), voice = flag(said, LOCAL_MODES[VOICE]);
                    int at = volume == null || !volume.matches("\\d{1,3}") ? -1 : Math.min(100, Integer.parseInt(volume));
                    if (at >= 0 || muted >= 0 || night >= 0 || voice >= 0) listener.changed(speaker, at, muted, night, voice);
                }
            } catch (IOException e) {
                if (!ended) listener.lost(speaker);
            }
            end();
        }
    }
}
