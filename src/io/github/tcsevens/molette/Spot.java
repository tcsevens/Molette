// SPDX-License-Identifier: MIT
package io.github.tcsevens.molette;

import android.content.Context;
import android.view.Gravity;

/** Where on the screen the bar goes: one of nine places. */
final class Spot {
    private Spot() {}

    static int column(Context c) { return VolumeService.prefs(c).getInt("column", 2); }

    static int row(Context c) { return VolumeService.prefs(c).getInt("row", 1); }

    /** Moves by one place and returns whether there was room to. */
    static boolean move(Context c, int columns, int rows) {
        int column = column(c) + columns, row = row(c) + rows;
        if (column < 0 || column > 2 || row < 0 || row > 2) return false;
        VolumeService.prefs(c).edit().putInt("column", column).putInt("row", row).apply();
        return true;
    }

    static int gravity(Context c) {
        int[] across = {Gravity.LEFT, Gravity.CENTER_HORIZONTAL, Gravity.RIGHT};
        int[] down = {Gravity.TOP, Gravity.CENTER_VERTICAL, Gravity.BOTTOM};
        return across[column(c)] | down[row(c)];
    }

    static String label(Context c) {
        return c.getResources().getStringArray(R.array.places)[row(c) * 3 + column(c)];
    }
}
