// SPDX-License-Identifier: MIT
package app.molette.tv;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/** What happened lately, kept on the device, also after a crash. Holds no room names and no keys but the volume ones. */
public final class Journal {
    public static final String FILE = "journal.txt"; // its name, among the app's own files
    private static final int LINES = 400;
    private static final ArrayDeque<String> lines = new ArrayDeque<>();
    private static File file;
    private static int written;

    private Journal() {}

    /** Reads back what was saved, and from then on also notes crashes. */
    public static synchronized void open(File in) {
        if (file != null) return;
        file = in;
        if (in.exists()) {
            try (FileInputStream from = new FileInputStream(in)) {
                byte[] all = new byte[(int) Math.min(in.length(), 1 << 20)];
                int size = 0;
                for (int n; size < all.length && (n = from.read(all, size, all.length - size)) > 0; ) size += n;
                for (String line : new String(all, 0, size, "UTF-8").split("\n")) if (!line.isEmpty()) keep(line);
            } catch (IOException lost) {
                // Start afresh.
            }
        }
        rewrite();
        final Thread.UncaughtExceptionHandler usual = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override public void uncaughtException(Thread t, Throwable e) {
                StringWriter trace = new StringWriter();
                e.printStackTrace(new PrintWriter(trace));
                add("CRASH (" + t.getName() + ")\n" + trace);
                if (usual != null) usual.uncaughtException(t, e);
            }
        });
    }

    public static synchronized void add(String what) {
        String line = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.ROOT).format(new Date()) + "  " + what.trim();
        for (String part : line.split("\n")) keep(part);
        if (file == null) return;
        if (written > 2 * LINES) {
            rewrite();
            return;
        }
        written++;
        save(line + "\n", true);
    }

    public static synchronized String all() {
        StringBuilder b = new StringBuilder();
        for (String line : lines) b.append(line).append('\n');
        return b.toString();
    }

    public static synchronized void clear() {
        lines.clear();
        rewrite();
    }

    private static void keep(String line) {
        lines.add(line);
        while (lines.size() > LINES) lines.remove();
    }

    private static void rewrite() {
        written = 0;
        if (file != null) save(all(), false);
    }

    private static void save(String text, boolean more) {
        try (FileOutputStream out = new FileOutputStream(file, more)) {
            out.write(text.getBytes("UTF-8"));
        } catch (IOException full) {
            // It's still in memory.
        }
    }
}
