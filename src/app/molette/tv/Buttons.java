// SPDX-License-Identifier: MIT
package app.molette.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.KeyEvent;
import java.util.Locale;

/** The remote's buttons that were chosen for something. */
public final class Buttons {
    /** What a button can be chosen for, and the names under which it's saved, in the same order. */
    public static final int MUTE = 0, POWER = 1, NIGHT = 2, VOICE = 3, APP = 4;
    public static final String[] KEYS = {"muteKey", "powerKey", "nightKey", "voiceKey", "appKey"};

    /** Buttons Android has no name for are told apart by their scan code, kept at this or below. */
    private static final int UNNAMED = -1000;

    private Buttons() {}

    /** The sound mode that a role changes, or -1. */
    public static int mode(int role) { return role < NIGHT || role > VOICE ? -1 : role - NIGHT; }

    /** The button chosen, as {@link #id} gives it, or 0. */
    static int chosen(Context c, int role) { return Prefs.of(c).getInt(KEYS[role], 0); }

    public static boolean isChosen(Context c, int role) { return Prefs.of(c).contains(KEYS[role]); }

    /** Tells buttons apart, also those without a key code. */
    static int id(KeyEvent e) {
        return e.getKeyCode() != KeyEvent.KEYCODE_UNKNOWN ? e.getKeyCode() : UNNAMED - e.getScanCode();
    }

    static void choose(Context c, int role, int id) {
        SharedPreferences.Editor edit = Prefs.of(c).edit();
        for (String other : KEYS) if (Prefs.of(c).getInt(other, 0) == id) edit.remove(other); // a button does one thing
        edit.putInt(KEYS[role], id).apply();
    }

    public static void forget(Context c, int role) { Prefs.of(c).edit().remove(KEYS[role]).apply(); }

    /** Whether a button may get another use. The remote would be unusable without some of them. */
    static boolean isFree(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_HOME: case KeyEvent.KEYCODE_POWER: case KeyEvent.KEYCODE_SLEEP:
            case KeyEvent.KEYCODE_WAKEUP: case KeyEvent.KEYCODE_VOLUME_UP: case KeyEvent.KEYCODE_VOLUME_DOWN:
                return false;
            default:
                return true;
        }
    }

    static boolean isOk(int code) {
        return code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER;
    }

    /** What to call the button chosen for something. */
    public static String name(Context c, int role) {
        int id = chosen(c, role);
        if (id == 0) return "";
        if (id <= UNNAMED) return c.getString(R.string.key_other, String.valueOf(UNNAMED - id));
        switch (id) {
            case KeyEvent.KEYCODE_VOLUME_MUTE: return c.getString(R.string.mute);
            case KeyEvent.KEYCODE_ASSIST: case KeyEvent.KEYCODE_VOICE_ASSIST: case KeyEvent.KEYCODE_SEARCH: return "Assistant";
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: return c.getString(R.string.key_play);
            case KeyEvent.KEYCODE_SETTINGS: return c.getString(R.string.settings);
            case KeyEvent.KEYCODE_BOOKMARK: return c.getString(R.string.key_favorite);
            case KeyEvent.KEYCODE_TV_INPUT: return c.getString(R.string.key_input);
            case KeyEvent.KEYCODE_MENU: return "Menu";
            case KeyEvent.KEYCODE_PROG_RED: return c.getString(R.string.key_red);
            case KeyEvent.KEYCODE_PROG_GREEN: return c.getString(R.string.key_green);
            case KeyEvent.KEYCODE_PROG_YELLOW: return c.getString(R.string.key_yellow);
            case KeyEvent.KEYCODE_PROG_BLUE: return c.getString(R.string.key_blue);
            default:
                String code = KeyEvent.keyCodeToString(id).replace("KEYCODE_", "").replace('_', ' ');
                return c.getString(R.string.key_other, code.toLowerCase(Locale.ROOT));
        }
    }
}
