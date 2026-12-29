// SPDX-License-Identifier: MIT
package io.github.tcsevens.molette;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Looks for speakers with SSDP, UPnP's roll call.
 * From Pochette, https://github.com/tcsevens/Pochette, by the same author.
 */
final class Discovery {
    private static final String PLAYER = "ZonePlayer", RENDERER = "MediaRenderer";
    private static final int CALLS = 3, PAUSE_MS = 400;

    static InetSocketAddress everyone = new InetSocketAddress("239.255.255.250", 1900); // changed by the test only

    private Discovery() {}

    /** The IP addresses of the Sonos players that answer and, if wanted, the description URLs of the other renderers. */
    static List<String> ssdp(boolean others, int waitMs) {
        Set<String> found = new LinkedHashSet<>();
        DatagramSocket s = null;
        try {
            s = new DatagramSocket();
            s.setSoTimeout(PAUSE_MS);
            long start = System.currentTimeMillis();
            int calls = 0;
            // Calls again while it waits, as a datagram can get lost.
            for (long spent = 0; spent < waitMs; spent = System.currentTimeMillis() - start) {
                if (calls < CALLS && spent >= calls * PAUSE_MS) {
                    call(s, PLAYER);
                    if (others) call(s, RENDERER);
                    calls++;
                }
                DatagramPacket p = new DatagramPacket(new byte[2048], 2048);
                try {
                    s.receive(p);
                } catch (SocketTimeoutException quiet) {
                    continue;
                }
                String who = who(p, others);
                if (who != null) found.add(who);
            }
        } catch (Exception offline) {
            // Whoever answered before that still counts.
        } finally {
            if (s != null) s.close();
        }
        return new ArrayList<>(found);
    }

    private static void call(DatagramSocket s, String device) throws Exception {
        StringBuilder msg = new StringBuilder("M-SEARCH * HTTP/1.1\r\n");
        for (String line : new String[] {"HOST: 239.255.255.250:1900", "MAN: \"ssdp:discover\"", "MX: 1",
                "ST: urn:schemas-upnp-org:device:" + device + ":1", ""}) msg.append(line).append("\r\n");
        byte[] d = msg.toString().getBytes("UTF-8");
        s.send(new DatagramPacket(d, d.length, everyone));
    }

    private static String who(DatagramPacket p, boolean others) throws Exception {
        String r = new String(p.getData(), 0, p.getLength(), "UTF-8"), ip = p.getAddress().getHostAddress();
        if (r.contains("Sonos") || r.contains(PLAYER)) return ip;
        String at = others ? Speaker.header(r, "LOCATION") : null;
        return at != null && at.startsWith("http://" + ip + ":") ? at : null; // only a page of its own
    }
}
