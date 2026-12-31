// SPDX-License-Identifier: MIT
package app.molette.tv.speaker;

import static app.molette.tv.speaker.SpeakerTest.check;

import com.sun.net.httpserver.HttpServer;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.regex.*;

/** Pretends to be a speaker with UPnP: a Sonos, or another brand. */
final class FakeUpnp {
    final HttpServer h;
    final boolean sonos;
    final int max;
    int volume, mute, night, voice, renewals, signups;
    int limit = 100, loudest;
    volatile int format;
    volatile boolean off, plain, stubborn, ultra;
    int enhanced;
    volatile FakeLocal twin;
    volatile String callback;
    volatile boolean forget, noEvents;

    FakeUpnp(boolean sonos, int max, int volume) throws Exception {
        this.sonos = sonos;
        this.max = max;
        this.volume = volume;
        h = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String control = sonos ? "/MediaRenderer/RenderingControl/Control" : "/rc/ctl",
                event = sonos ? "/MediaRenderer/RenderingControl/Event" : "/rc/evt";
        text(
                "/xml/device_description.xml",
                "<modelName>Sonos Arc</modelName><roomName>Salon &amp; TV</roomName>");
        text(
                "/desc.xml",
                "<friendlyName>Barre du"
                    + " salon</friendlyName><modelName>HW-X</modelName><service><serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType><controlURL>/av</controlURL></service><service>\n"
                    + "<serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType><SCPDURL>rc.xml</SCPDURL><controlURL>rc/ctl</controlURL><eventSubURL>/rc/evt</eventSubURL></service>");
        text(
                "/evil.xml",
                "<service><serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType><controlURL>http://10.9.9.9/x</controlURL></service>");
        text(
                "/rc.xml",
                "<stateVariable><name>Mute</name></stateVariable><stateVariable><name>Volume</name><dataType>ui2</dataType><allowedValueRange><minimum>0</minimum><maximum>"
                        + max
                        + "</maximum></allowedValueRange></stateVariable>");
        h.createContext(
                control,
                e -> {
                    String b = new String(e.getRequestBody().readAllBytes()), r = "";
                    if (off) {
                        e.sendResponseHeaders(403, -1);
                        e.close();
                        return;
                    }
                    if (twin != null) {
                        night = twin.night ? 1 : 0;
                        voice = twin.voice ? 1 : 0;
                    }
                    if (stubborn && b.contains("u:SetEQ")) {
                        if (b.contains("NightMode")) {
                            e.sendResponseHeaders(200, -1);
                            e.close();
                            return;
                        }
                        byte[] x = "<s:Fault><errorCode>402</errorCode></s:Fault>".getBytes();
                        e.sendResponseHeaders(500, x.length);
                        e.getResponseBody().write(x);
                        e.close();
                        return;
                    }
                    if (ultra && b.contains("SpeechEnhanceEnabled")) {
                        if (b.contains("u:SetEQ"))
                            enhanced = b.contains("<DesiredValue>1<") ? 1 : 0;
                        r = "<CurrentValue>" + enhanced + "</CurrentValue>";
                        e.sendResponseHeaders(200, r.length());
                        e.getResponseBody().write(r.getBytes());
                        e.close();
                        return;
                    }
                    if (ultra && b.contains("u:SetEQ") && b.contains("DialogLevel")) {
                        e.sendResponseHeaders(200, -1);
                        e.close();
                        return;
                    }
                    if (sonos && !plain && b.contains("VolumeScalingFactor")) {
                        Matcher to = Pattern.compile("<DesiredValue>(\\d+)<").matcher(b);
                        if (to.find()) {
                            limit = Integer.parseInt(to.group(1));
                            loudest = Math.max(loudest, this.volume * limit);
                        }
                        r = "<CurrentValue>" + limit + "</CurrentValue>";
                        e.sendResponseHeaders(200, r.length());
                        e.getResponseBody().write(r.getBytes());
                        e.close();
                        return;
                    }
                    boolean n = b.contains("<EQType>NightMode<"),
                            eq = sonos && !plain && (n || b.contains("<EQType>DialogLevel<"));
                    Matcher rel = Pattern.compile("<Adjustment>(-?\\d+)<").matcher(b),
                            abs = Pattern.compile("<DesiredVolume>(\\d+)<").matcher(b);
                    if (b.contains("u:GetVolume"))
                        r = "<CurrentVolume>" + this.volume + "</CurrentVolume>";
                    else if (b.contains("u:GetMute")) r = "<CurrentMute>" + mute + "</CurrentMute>";
                    else if (b.contains("u:SetMute")) mute = b.contains("<DesiredMute>1<") ? 1 : 0;
                    else if (sonos && rel.find()) {
                        this.volume =
                                Math.max(
                                        0,
                                        Math.min(
                                                100, this.volume + Integer.parseInt(rel.group(1))));
                        r = "<NewVolume>" + this.volume + "</NewVolume>";
                    } else if (eq && b.contains("u:GetEQ"))
                        r = "<CurrentValue>" + (n ? night : voice) + "</CurrentValue>";
                    else if (eq && b.contains("u:SetEQ")) {
                        int to = b.contains("<DesiredValue>1<") ? 1 : 0;
                        if (n) night = to;
                        else voice = to;
                    } else if (abs.find()) {
                        this.volume = Integer.parseInt(abs.group(1));
                        loudest = Math.max(loudest, this.volume * limit);
                    } else {
                        e.sendResponseHeaders(500, -1);
                        e.close();
                        return;
                    }
                    e.sendResponseHeaders(200, r.length() == 0 ? -1 : r.length());
                    e.getResponseBody().write(r.getBytes());
                    e.close();
                });
        h.createContext(
                event,
                e -> {
                    boolean renew = e.getRequestHeaders().containsKey("SID");
                    if (noEvents || renew && forget) {
                        forget = false;
                        e.sendResponseHeaders(412, -1);
                        e.close();
                        return;
                    }
                    if (renew) renewals++;
                    else {
                        signups++;
                        callback =
                                e.getRequestHeaders().getFirst("CALLBACK").replaceAll("[<>]", "");
                    }
                    e.getResponseHeaders().set("SID", "uuid:1");
                    e.sendResponseHeaders(200, -1);
                    e.close();
                });
        h.createContext(
                "/DeviceProperties/Control",
                e -> {
                    byte[] r = ("<HTAudioIn>" + format + "</HTAudioIn>").getBytes();
                    e.sendResponseHeaders(off ? 403 : 200, off ? -1 : r.length);
                    if (!off) e.getResponseBody().write(r);
                    e.close();
                });
        h.start();
    }

    int port() {
        return h.getAddress().getPort();
    }

    void text(String path, String s) {
        h.createContext(
                path,
                e -> {
                    byte[] b = s.getBytes("UTF-8");
                    e.sendResponseHeaders(200, b.length);
                    e.getResponseBody().write(b);
                    e.close();
                });
    }

    void announce(String attributes) throws Exception {
        String x =
                "<LastChange>&lt;Event&gt;"
                        + attributes
                                .replace("<", "&lt;")
                                .replace(">", "&gt;")
                                .replace("\"", "&quot;")
                        + "&lt;/Event&gt;</LastChange>";
        URI u = URI.create(callback);
        try (Socket s = new Socket(u.getHost(), u.getPort())) {
            s.getOutputStream()
                    .write(
                            ("NOTIFY / HTTP/1.1\r\nContent-Length: " + x.length() + "\r\n\r\n" + x)
                                    .getBytes());
            check(
                    new String(s.getInputStream().readAllBytes()).startsWith("HTTP/1.1 200"),
                    "announcement acknowledged");
        }
    }
}
