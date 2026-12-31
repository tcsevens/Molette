// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.app.Activity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import app.molette.tv.Look;
import app.molette.tv.Prefs;
import app.molette.tv.R;
import app.molette.tv.SpeakerControl;
import app.molette.tv.VolumeService;
import app.molette.tv.speaker.Speaker;

/**
 * One page of the settings: a heading, then a list of rows. A new one is made each time a page opens, by {@link Navigator},
 * which calls {@link #build}, then {@link #update} five times a second, and {@link #leave} at the end.
 */
public abstract class Page {
    final Navigator navigator;
    final Activity activity;
    final Ui ui;
    /** The first child is the heading, and the rows come after it. */
    final LinearLayout list;
    /** Whether another page has taken its place, for answers that come late. */
    boolean left;

    private final int title;
    private TextView note; // under the title

    /** This runs for a page that only gives its name to "back" too, so everything else belongs in {@link #build}. */
    Page(Navigator navigator, int title) {
        this.navigator = navigator;
        this.title = title;
        activity = navigator.activity;
        ui = navigator.ui;
        list = navigator.list;
    }

    /** Fills the page, starting with {@link #heading}. */
    abstract void build();

    /** Gives the focus to the row it starts on. */
    abstract void focusStart();

    /** The page that Back leads to, or null to leave the app. */
    Page parent() { return new HomePage(navigator); }

    /** What Back to this page is called. */
    int name() { return title; }

    /** Follows what can change by itself. */
    void update() {}

    /** The app is no longer on the screen. */
    void pause() {}

    /** Another page takes its place. */
    void leave() {}

    // What it's about

    static SpeakerControl control() {
        VolumeService service = VolumeService.running;
        return service == null ? null : service.control;
    }

    /** The speaker in use, or null. */
    static Speaker speaker() { return control() == null ? null : control().speaker(); }

    /** Whether the speaker is known not to have a sound mode. Not for -1, which is none. */
    static boolean lacks(int mode) { return mode >= 0 && control() != null && control().lacks(mode); }

    final String string(int id) { return activity.getString(id); }

    // The heading

    /** About is what's written under the title, or null. */
    final void heading(String about) {
        LinearLayout head = ui.column();
        head.setPadding(ui.dp(4), 0, ui.dp(4), ui.dp(8));
        Page parent = parent();
        if (parent != null) ui.text(head, "‹  " + string(parent.name()), 14, Look.REGULAR, Look.SOFT);
        ui.text(head, string(title), 28, Look.MEDIUM, Look.TEXT);
        note = ui.text(head, "", 14, Look.REGULAR, Look.SOFT);
        note.setLineSpacing(ui.dp(3), 1);
        ui.spaceAbove(note, 6);
        if (about == null) note.setVisibility(View.GONE); else note.setText(about);
        list.addView(head);
    }

    final void addToHeading(String more) { note.append(more); }

    /** Says something under the title, in place of what was there. */
    final void say(int what, int color) {
        note.setVisibility(View.VISIBLE);
        note.setText(string(what));
        note.setTextColor(color);
    }

    // Rows

    /** Gives the focus to a row, counted from 0. */
    final void focus(int row) {
        View v = list.getChildAt(row + 1);
        if (v != null) v.requestFocus();
    }

    /** Adds a row. About is under its name, and the value on the right. Each can be null. */
    final Row row(String name, String about, String value, Runnable action) {
        Row row = new Row(ui, name, about, value, action);
        list.addView(row, ui.below());
        return row;
    }

    final Row row(int name, int about, Runnable action) {
        return row(string(name), about == 0 ? null : string(about), null, action);
    }

    /** A row that opens another page, and gets the focus back after it. */
    final Row link(String name, String about, String value, final Page to) {
        final int at = list.getChildCount() - 1;
        return row(name, about, value, new Runnable() {
            @Override public void run() {
                navigator.remember(Page.this, at);
                navigator.open(to);
            }
        });
    }

    /** A gray row for what this speaker can't do: it leads nowhere, and pressing it only says why. */
    final Row locked(String name, String about, final int why) {
        Row row = row(name, about, null, new Runnable() { @Override public void run() { notice(why); } });
        Ui.dim(row, true);
        return row;
    }

    /** A gray row for what a Sonos only does with UPnP, which is off: pressing it says so, and checks again. */
    final Row needsUpnp(String name, String about) {
        Row row = row(name, about, null, new Runnable() {
            @Override public void run() {
                notice(R.string.needs_upnp);
                if (control() != null) control().reconnect(); // it may be on again
            }
        });
        Ui.dim(row, true);
        return row;
    }

    /** A row that turns a setting of {@link Prefs} on or off. */
    final Row toggle(String name, String about, final String key, final int yes, final int no) {
        final Row[] row = new Row[1];
        row[0] = row(name, about, string(Prefs.isOn(activity, key) ? yes : no), new Runnable() {
            @Override public void run() {
                boolean now = !Prefs.isOn(activity, key);
                Prefs.of(activity).edit().putBoolean(key, now).apply();
                row[0].setValue(string(now ? yes : no));
                toggled();
            }
        });
        return row[0];
    }

    /** A setting was changed with {@link #toggle}. */
    void toggled() {}

    /** Lets left (-1) and right (1) change a row's value. */
    static void adjustable(Row row, final Adjuster adjuster) {
        row.setOnKeyListener(new View.OnKeyListener() {
            @Override public boolean onKey(View v, int code, KeyEvent e) {
                if (code != KeyEvent.KEYCODE_DPAD_LEFT && code != KeyEvent.KEYCODE_DPAD_RIGHT) return false;
                if (e.getAction() == KeyEvent.ACTION_DOWN) adjuster.adjust(code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1);
                return true;
            }
        });
    }

    interface Adjuster { void adjust(int direction); }

    final void notice(int what) { Toast.makeText(activity, string(what), Toast.LENGTH_SHORT).show(); }

    final Runnable opens(final Page to) {
        return new Runnable() { @Override public void run() { navigator.open(to); } };
    }
}
