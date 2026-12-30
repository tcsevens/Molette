// SPDX-License-Identifier: MIT
package app.molette.tv.overlay;

import android.content.Context;
import android.view.Gravity;
import app.molette.tv.Prefs;
import app.molette.tv.R;

/** Where on the screen the bar goes: one of nine places. */
public final class Spot {
    private Spot() {}

    public static int column(Context c) { return Prefs.of(c).getInt(Prefs.COLUMN, 2); }

    public static int row(Context c) { return Prefs.of(c).getInt(Prefs.ROW, 1); }

    /** Moves by one place and returns whether there was room to. */
    public static boolean move(Context c, int columns, int rows) {
        int column = column(c) + columns, row = row(c) + rows;
        if (column < 0 || column > 2 || row < 0 || row > 2) return false;
        Prefs.of(c).edit().putInt(Prefs.COLUMN, column).putInt(Prefs.ROW, row).apply();
        return true;
    }

    public static int gravity(Context c) {
        int[] across = {Gravity.LEFT, Gravity.CENTER_HORIZONTAL, Gravity.RIGHT};
        int[] down = {Gravity.TOP, Gravity.CENTER_VERTICAL, Gravity.BOTTOM};
        return across[column(c)] | down[row(c)];
    }

    public static String label(Context c) {
        return c.getResources().getStringArray(R.array.places)[row(c) * 3 + column(c)];
    }
}
