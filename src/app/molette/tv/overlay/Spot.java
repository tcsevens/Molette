// SPDX-License-Identifier: MIT
package app.molette.tv.overlay;

import android.content.Context;
import android.view.Gravity;
import app.molette.tv.Prefs;
import app.molette.tv.R;

/** Where something goes on the screen: one of nine places. */
public final class Spot {
    /** The volume bar, at first in the middle of the right side. */
    public static final Spot BAR = new Spot(Prefs.COLUMN, 2, Prefs.ROW, 1);
    /** The notification for a new sound format, at first at the top. */
    public static final Spot FORMAT = new Spot(Prefs.FORMAT_COLUMN, 1, Prefs.FORMAT_ROW, 0);

    private final String columnKey, rowKey;
    private final int firstColumn, firstRow;

    private Spot(String columnKey, int firstColumn, String rowKey, int firstRow) {
        this.columnKey = columnKey;
        this.firstColumn = firstColumn;
        this.rowKey = rowKey;
        this.firstRow = firstRow;
    }

    /** From 0 to 2, from the left. */
    public int column(Context c) { return Prefs.of(c).getInt(columnKey, firstColumn); }

    /** From 0 to 2, from the top. */
    public int row(Context c) { return Prefs.of(c).getInt(rowKey, firstRow); }

    /** Moves by one place and returns whether there was room to. */
    public boolean move(Context c, int columns, int rows) {
        int column = column(c) + columns, row = row(c) + rows;
        if (column < 0 || column > 2 || row < 0 || row > 2) return false;
        Prefs.of(c).edit().putInt(columnKey, column).putInt(rowKey, row).apply();
        return true;
    }

    public int gravity(Context c) {
        int[] across = {Gravity.LEFT, Gravity.CENTER_HORIZONTAL, Gravity.RIGHT};
        int[] down = {Gravity.TOP, Gravity.CENTER_VERTICAL, Gravity.BOTTOM};
        return across[column(c)] | down[row(c)];
    }

    public String label(Context c) {
        return c.getResources().getStringArray(R.array.places)[row(c) * 3 + column(c)];
    }
}
