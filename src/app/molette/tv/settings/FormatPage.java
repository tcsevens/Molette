// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.content.Context;
import app.molette.tv.Prefs;
import app.molette.tv.R;
import app.molette.tv.overlay.BadgeView;
import app.molette.tv.overlay.NoteView;
import app.molette.tv.overlay.Spot;

/** The sound format: a notification when it changes, and a logo in the bar. */
final class FormatPage extends Page {
    private Preview preview;

    FormatPage(Navigator navigator) { super(navigator, R.string.format); }

    @Override Page parent() { return new DisplayPage(navigator); }

    /** What's on, for the row that leads here. */
    static int summary(Context c) {
        boolean note = Prefs.isOn(c, Prefs.FORMAT_NOTE), logo = Prefs.isOn(c, Prefs.FORMAT_IN_BAR);
        return note && logo ? R.string.format_both : note ? R.string.format_note : logo ? R.string.format_logo : R.string.hidden;
    }

    @Override void build() {
        heading(string(R.string.format_why));
        preview = new Preview(navigator, Preview.FORMAT);
        final Row[] note = new Row[1];
        note[0] = row(string(R.string.format_note), null, string(when()), new Runnable() {
            @Override public void run() {
                boolean on = Prefs.isOn(activity, Prefs.FORMAT_NOTE), every = Prefs.isOn(activity, Prefs.FORMAT_EVERY);
                Prefs.of(activity).edit().putBoolean(Prefs.FORMAT_NOTE, !on || every).putBoolean(Prefs.FORMAT_EVERY, !on).apply();
                note[0].setValue(string(when()));
                preview.draw();
            }
        });
        toggle(string(R.string.format_bar), null, Prefs.FORMAT_IN_BAR, R.string.yes, R.string.no);
        link(string(R.string.position), null, Spot.FORMAT.label(activity), new PositionPage(navigator, Spot.FORMAT));
        final Row[] clear = new Row[1];
        clear[0] = row(string(R.string.clear), null, NoteView.clear(activity) + " %", new Runnable() {
            @Override public void run() {
                int next = BadgeView.clearer(NoteView.clear(activity));
                Prefs.of(activity).edit().putInt(Prefs.FORMAT_CLEAR, next).apply();
                clear[0].setValue(next + " %");
                preview.draw();
            }
        });
    }

    /** For every video, only when the format changes, or never. */
    private int when() {
        if (!Prefs.isOn(activity, Prefs.FORMAT_NOTE)) return R.string.no;
        return Prefs.isOn(activity, Prefs.FORMAT_EVERY) ? R.string.format_every : R.string.format_change;
    }

    @Override void focusStart() { focus(navigator.lastRow(this)); }

    @Override void update() { preview.update(); }

    @Override void toggled() { preview.draw(); }
}
