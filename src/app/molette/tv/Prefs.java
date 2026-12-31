// SPDX-License-Identifier: MIT
package app.molette.tv;

import android.content.Context;
import android.content.SharedPreferences;

/** The settings, as they're saved. A name can't change without losing what people chose. */
public final class Prefs {
    // Speaker
    public static final String HOST = "host"; // an IP address or URL, or "" to find the speaker by itself
    public static final String PICKED = "picked"; // whether HOST comes from the list, rather than typed in

    // Display. What's on or off is on at first.
    public static final String LANGUAGE = "lang";
    public static final String STYLE = "style", NUMBER = "number", COLUMN = "column", ROW = "row";
    public static final String SHOW_MUTE = "showMute";
    public static final String RING_IN_BAR = "hint", RING_SPOT = "ringSpot", RING_CLEAR = "ringClear";

    /** The sound format: its notification, also for a video with the same one as before, and its logo in the bar. */
    public static final String FORMAT_NOTE = "formatNote", FORMAT_EVERY = "formatEvery", FORMAT_IN_BAR = "formatBar";
    public static final String FORMAT_IN_PLUS = "formatPlus"; // with the plus and minus bar only
    public static final String FORMAT_COLUMN = "formatColumn", FORMAT_ROW = "formatRow", FORMAT_CLEAR = "formatClear";

    // Buttons. The ones chosen for something are in Buttons.
    public static final String APP = "app"; // the package name of the one that a button opens
    public static final String STEP = "step", HOLD_OK = "holdOk";
    public static final int MOST_STEP = 10;

    private Prefs() {}

    public static SharedPreferences of(Context c) { return c.getSharedPreferences("settings", Context.MODE_PRIVATE); }

    public static String host(Context c) { return of(c).getString(HOST, ""); }

    public static boolean picked(Context c) { return of(c).getBoolean(PICKED, false); }

    /** How much a press changes the volume. */
    public static int step(Context c) { return of(c).getInt(STEP, 2); }

    public static boolean isOn(Context c, String key) {
        boolean atFirst = !key.equals(FORMAT_NOTE) && !key.equals(FORMAT_EVERY);
        return of(c).getBoolean(key, atFirst);
    }

    public static boolean showsMute(Context c) { return isOn(c, SHOW_MUTE); }

    /** Whether holding OK opens the panel. */
    public static boolean holdsOk(Context c) { return isOn(c, HOLD_OK); }
}
