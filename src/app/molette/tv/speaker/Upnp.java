// SPDX-License-Identifier: MIT
package app.molette.tv.speaker;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * UPnP's calls and pages over HTTP.
 * From Pochette, https://github.com/tcsevens/Pochette, by the same author.
 */
final class Upnp {
    private static final int TIMEOUT_MS = 1500, MAX_BYTES = 262144;
    private static final Pattern ENTITY = Pattern.compile("&(amp|lt|gt|quot|apos);");

    private Upnp() {}

    /** Calls an action, and returns the answer. An error's number, if there is one, is in the exception. */
    static String soap(URL url, String service, String action, String args) throws IOException {
        String call = "<u:" + action + " xmlns:u=\"" + service + "\">" + args + "</u:" + action + ">";
        String body = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
                + "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">"
                + "<s:Body>" + call + "</s:Body></s:Envelope>";
        return answer(url, action, service + "#" + action, body.getBytes("UTF-8"));
    }

    static String page(URL url) throws IOException { return answer(url, url.getPath(), null, null); }

    private static String answer(URL url, String what, String soapAction, byte[] data) throws IOException {
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(TIMEOUT_MS);
            c.setReadTimeout(TIMEOUT_MS);
            if (data != null) {
                c.setDoOutput(true);
                c.setRequestMethod("POST");
                c.setRequestProperty("SOAPACTION", '"' + soapAction + '"');
                c.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"");
                c.setFixedLengthStreamingMode(data.length); // or the platform may silently send a relative change twice
                OutputStream os = c.getOutputStream();
                os.write(data);
                os.close();
            }
            int code = c.getResponseCode();
            String resp = readAll(code >= 400 ? c.getErrorStream() : c.getInputStream());
            if (code == 200) return resp;
            String ec = tag(resp, "errorCode");
            throw new IOException(what + " answered " + code + (ec == null ? "" : ", error " + ec));
        } finally {
            c.disconnect();
        }
    }

    private static String readAll(InputStream is) throws IOException {
        if (is == null) return "";
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n = is.read(b);
        while (n > 0 && bo.size() < MAX_BYTES) {
            bo.write(b, 0, n);
            n = is.read(b);
        }
        is.close();
        return bo.toString("UTF-8");
    }

    /** The text in the first tag with this name, or null if it's missing, empty or too long to be a name or a number. */
    static String tag(String xml, String name) {
        Matcher m = Pattern.compile("<" + name + ">([^<]*)</" + name + ">").matcher(xml);
        String s = m.find() ? unescape(m.group(1)).trim() : "";
        return s.isEmpty() || s.length() > 300 ? null : s;
    }

    /** The number in the first tag with this name. */
    static int number(String xml, String tag) throws IOException {
        String s = tag(xml, tag);
        if (s == null || !s.matches("\\d{1,9}")) throw new IOException("no " + tag);
        return Integer.parseInt(s);
    }

    static String unescape(String s) {
        Matcher m = ENTITY.matcher(s);
        StringBuilder sb = new StringBuilder(s.length());
        int from = 0;
        for (; m.find(); from = m.end()) sb.append(s, from, m.start()).append(sign(m.group(1)));
        return sb.append(s, from, s.length()).toString();
    }

    private static char sign(String entity) {
        switch (entity) {
            case "lt": return '<';
            case "gt": return '>';
            case "quot": return '"';
            case "apos": return '\'';
            default: return '&';
        }
    }
}
