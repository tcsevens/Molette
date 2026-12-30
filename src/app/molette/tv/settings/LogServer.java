// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import app.molette.tv.speaker.Http;
import java.io.Closeable;
import java.io.IOException;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLEncoder;
import java.security.SecureRandom;

/** Shows the log to a phone on the same network, at an address that can't be guessed, while its page is open on the TV. */
final class LogServer implements Closeable {
    static final String SUPPORT = "pochette.support@gmail.com";
    private static final int MAIL_CHARS = 9000;

    private final ServerSocket server;
    private final String path, text;
    private final String[] words; // title, note, download, copy, copied, selected, email, what to write in it, note if it's cut
    final String url;

    LogServer(String text, String... words) throws IOException {
        this.words = words;
        this.text = text;
        path = "/" + Long.toHexString(new SecureRandom().nextLong() | 1L << 60);
        String here;
        try (DatagramSocket s = new DatagramSocket()) { // sends nothing: it only asks which way out is used
            s.connect(InetAddress.getByName("239.255.255.250"), 1900);
            here = s.getLocalAddress().getHostAddress();
        }
        if (here.equals("0.0.0.0") || here.contains(":")) throw new IOException("offline");
        server = new ServerSocket(0);
        url = "http://" + here + ":" + server.getLocalPort() + path;
        Thread t = new Thread("log-page") {
            @Override public void run() { serve(); }
        };
        t.setDaemon(true);
        t.start();
    }

    private void serve() {
        while (!server.isClosed()) {
            try (Socket s = server.accept()) {
                s.setSoTimeout(1500);
                String asked = Http.head(s.getInputStream()).split("\r\n")[0];
                if (asked.equals("GET " + path + " HTTP/1.1")) send(s, "200 OK", "text/html", "", page());
                else if (asked.equals("GET " + path + "/journal.txt HTTP/1.1")) {
                    send(s, "200 OK", "text/plain", "Content-Disposition: attachment; filename=\"molette-log.txt\"\r\n", text);
                } else send(s, "404 Not Found", "text/plain", "", "404");
            } catch (IOException | RuntimeException next) {
                // Wait for the next one.
            }
        }
    }

    private static void send(Socket s, String status, String type, String more, String body) throws IOException {
        byte[] b = body.getBytes("UTF-8");
        s.getOutputStream().write(("HTTP/1.1 " + status + "\r\nContent-Type: " + type + "; charset=utf-8\r\nContent-Length: " + b.length
                + "\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\n"
                + "Connection: close\r\n" + more + "\r\n").getBytes("UTF-8"));
        s.getOutputStream().write(b);
    }

    /** Opens the phone's mail app with the log in it. Nothing leaves until the person sends it. */
    private String mail() throws IOException {
        String log = text;
        if (log.length() > MAIL_CHARS) { // too long an address, and some mail apps drop it
            int from = log.indexOf('\n', log.length() - MAIL_CHARS + 1000);
            String end = log.substring(from < 0 ? log.length() - MAIL_CHARS + 1000 : from);
            log = log.substring(0, 1000) + "\n[...]\n" + words[8] + "\n[...]" + end;
        }
        return "mailto:" + SUPPORT + "?subject=" + encode(words[0]) + "&amp;body=" + encode(words[7] + "\n\n\n\n" + log);
    }

    private static String encode(String s) throws IOException {
        return URLEncoder.encode(s.replace("\r", "").replace("\n", "\r\n"), "UTF-8").replace("+", "%20");
    }

    private String page() throws IOException {
        return "<!DOCTYPE html><html><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width\"><title>" + words[0] + "</title>"
                + "<style>body{margin:0;padding:20px;background:#0f1012;color:#f4f4f5;font:16px/1.5 system-ui,sans-serif}"
                + "h1{font-size:24px;margin:0 0 8px}p{color:#a3a7b0;margin:0 0 16px}"
                + "a,button{display:block;box-sizing:border-box;width:100%;padding:14px;margin:0 0 10px;"
                + "border:0;border-radius:14px;background:#f4f4f5;color:#131417;font:500 16px system-ui,sans-serif;"
                + "text-align:center;text-decoration:none}"
                + "textarea{box-sizing:border-box;width:100%;height:55vh;padding:12px;"
                + "border:0;border-radius:14px;background:#1b1d21;color:#f4f4f5;font:12px/1.5 monospace}</style>"
                + "<h1>" + words[0] + "</h1><p>" + words[1] + "</p>"
                + "<a href=\"" + mail() + "\">" + words[6] + "</a><p>" + SUPPORT + "</p>"
                + "<a href=\"" + path + "/journal.txt\">" + words[2] + "</a>"
                + "<button id=\"c\">" + words[3] + "</button><textarea id=\"t\" readonly>"
                + text.replace("&", "&amp;").replace("<", "&lt;")
                // An http page can't use the newer clipboard.
                + "</textarea><script>c.onclick=function(){t.focus();t.select();"
                + "c.textContent=document.execCommand('copy')?'" + words[4] + "':'" + words[5] + "'}</script></html>";
    }

    @Override public void close() {
        try {
            server.close();
        } catch (IOException ignored) {
            // It's going away anyway.
        }
    }
}
