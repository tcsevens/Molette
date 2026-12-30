// SPDX-License-Identifier: MIT
package app.molette.tv.speaker;

import java.io.IOException;
import java.io.InputStream;

/** The few pieces of HTTP that are read by hand. */
public final class Http {
    private static final int MAX_HEAD = 8192;

    private Http() {}

    /** Reads up to the empty line that ends an HTTP header. */
    public static String head(InputStream in) throws IOException {
        StringBuilder b = new StringBuilder();
        for (int c; (c = in.read()) >= 0 && b.length() < MAX_HEAD; ) {
            b.append((char) c);
            if (c == '\n' && b.length() > 3 && b.substring(b.length() - 4).equals("\r\n\r\n")) return b.toString();
        }
        throw new IOException("no header");
    }

    /** One line of a header, without its name, or null. */
    static String header(String head, String name) {
        for (String line : head.split("\r\n")) {
            int colon = line.indexOf(':');
            if (colon > 0 && line.substring(0, colon).trim().equalsIgnoreCase(name)) return line.substring(colon + 1).trim();
        }
        return null;
    }
}
