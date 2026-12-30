// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.widget.LinearLayout;
import java.util.HashMap;
import java.util.Map;

/** Goes from one page of the settings to another. */
public final class Navigator {
    final Activity activity;
    final Ui ui;
    final LinearLayout list; // where a page puts its rows
    final LeftSide side;
    final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<Class<?>, Integer> rows = new HashMap<>(); // the row last used on each page
    private Page page;

    public Navigator(Activity activity, Ui ui, LinearLayout list, LeftSide side) {
        this.activity = activity;
        this.ui = ui;
        this.list = list;
        this.side = side;
    }

    /** The first page. */
    public void start(boolean languageChanged, boolean serviceEnabled) {
        if (languageChanged) {
            remember(new DisplayPage(this), DisplayPage.LANGUAGE_ROW);
            open(new DisplayPage(this));
        } else open(serviceEnabled ? new HomePage(this) : new AccessPage(this));
        // The window gives focus to its first button when it opens.
        list.post(new Runnable() { @Override public void run() { page.focusStart(); } });
    }

    void open(Page to) {
        if (page != null) {
            page.left = true;
            page.leave();
        }
        page = to;
        side.showDial();
        list.removeAllViews();
        to.build();
        to.focusStart();
    }

    /** False if there's no page to go back to. */
    public boolean back() {
        Page to = page.parent();
        if (to != null) open(to);
        return to != null;
    }

    public void openSearch() { open(new SearchPage(this)); }

    public void openAddress() { open(new AddressPage(this)); }

    public void openAccess() { open(new AccessPage(this)); }

    public void update() { page.update(); }

    public void pause() { page.pause(); }

    /** Keeps the row that a page's focus comes back to. */
    void remember(Page page, int row) { rows.put(page.getClass(), row); }

    /** The row last used on a page of this kind, or 0. */
    int lastRow(Page page) {
        Integer row = rows.get(page.getClass());
        return row == null ? 0 : row;
    }
}
