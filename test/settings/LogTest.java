// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import static app.molette.tv.speaker.SpeakerTest.check;
import static app.molette.tv.speaker.SpeakerTest.fails;

import app.molette.tv.Journal;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.regex.*;

/** The log, its page for a phone, and the QR codes. */
public class LogTest {
    public static void main(String[] a) throws Exception {
        File f = File.createTempFile("journal", ".txt");
        Journal.open(f);
        for (int i = 0; i < 1500; i++) Journal.add("ligne " + i);
        String log = Journal.all();
        check(
                log.split("\n").length == 400
                        && log.trim().endsWith("ligne 1499")
                        && f.length() < 100000,
                "log keeps the last lines, file stays small");
        check(
                new String(Files.readAllBytes(f.toPath())).trim().endsWith("ligne 1499"),
                "log saved at once");
        LogServer w =
                new LogServer(
                        "a <b> é",
                        "Titre",
                        "Note",
                        "Télécharger",
                        "Copier",
                        "Copié",
                        "Choisi",
                        "Envoyer",
                        "Le souci :",
                        "coupé");
        {
            String m = LogServerMail.of(w);
            check(
                    m.startsWith("mailto:pochette.support@gmail.com?subject=Titre&body=")
                            && java.net.URLDecoder.decode(m, "UTF-8")
                                    .endsWith("Le souci :\r\n\r\n\r\n\r\na <b> é"),
                    "email with the log in it");
        }
        try (LogServer big =
                new LogServer(
                        "Molette 0.5 début"
                                + String.join(
                                        "",
                                        java.util.Collections.nCopies(
                                                3000, "\nligne é & \"x\" + 1"))
                                + "\nfin",
                        "T",
                        "n",
                        "g",
                        "c",
                        "d",
                        "s",
                        "m",
                        "b",
                        "coupé")) {
            String m = java.net.URLDecoder.decode(LogServerMail.of(big), "UTF-8");
            check(
                    m.contains("Molette 0.5 début")
                            && m.contains("coupé")
                            && m.endsWith("+ 1\r\nfin")
                            && m.length() < 11000,
                    "a long log is cut to its start and end");
        }
        String page = new String(new URL(w.url).openStream().readAllBytes(), "UTF-8");
        check(page.contains("a &lt;b> é"), "log page, escaped: " + w.url.length() + " characters");
        check(
                new String(new URL(w.url + "/journal.txt").openStream().readAllBytes(), "UTF-8")
                        .equals("a <b> é"),
                "download");
        fails(() -> new URL(w.url.replaceAll("[^/]*$", "x")).openStream(), "wrong address refused");
        w.close();
        if (a.length > 0)
            for (String line : Files.readAllLines(Paths.get(a[0]))) {
                StringBuilder b = new StringBuilder();
                for (boolean[] r : QrCode.encode(line)) {
                    for (boolean d : r) b.append(d ? '1' : '0');
                    b.append(' ');
                }
                Files.write(
                        Paths.get(a[0] + ".qr"),
                        (b + "\n").getBytes(),
                        StandardOpenOption.CREATE,
                        StandardOpenOption.APPEND);
            }
    }

    static class LogServerMail {
        static String of(LogServer w) throws Exception {
            Matcher m =
                    Pattern.compile("href=\"(mailto:[^\"]+)\"")
                            .matcher(
                                    new String(
                                            new java.net.URL(w.url).openStream().readAllBytes(),
                                            "UTF-8"));
            if (!m.find()) throw new IOException("no email link");
            return m.group(1).replace("&amp;", "&");
        }
    }
}
