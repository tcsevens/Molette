// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.view.View;
import app.molette.tv.Prefs;
import app.molette.tv.R;
import app.molette.tv.speaker.Speaker;

/** The three ways to choose the speaker, and its volume limit. */
final class SpeakerPage extends Page {
    private int shown; // what the limit's row was made from

    SpeakerPage(Navigator navigator) { super(navigator, R.string.speaker); }

    @Override void build() {
        heading(null);
        String fixed = Prefs.host(activity);
        boolean picked = Prefs.picked(activity);
        String name = speaker() == null ? "✓" : speaker().name + "  ✓";
        row(string(R.string.automatic), string(R.string.automatic_why), fixed.isEmpty() ? name : "", choose(navigator, "", false));
        link(string(R.string.by_hand), string(R.string.by_hand_why), !fixed.isEmpty() && picked ? name : "", new SearchPage(navigator));
        link(string(R.string.ip), string(R.string.ip_what), !fixed.isEmpty() && !picked ? fixed + "  ✓" : "", new AddressPage(navigator));
        shown = limitState();
        ui.spaceAbove(limitRow(), 18);
    }

    @Override void focusStart() { focus(Prefs.host(activity).isEmpty() ? 0 : Prefs.picked(activity) ? 1 : 2); }

    /** Saves the speaker to use, or none to find it by itself. Picked: from the list, rather than typed in. */
    static Runnable choose(final Navigator navigator, final String host, final boolean picked) {
        return new Runnable() {
            @Override public void run() {
                Prefs.of(navigator.activity).edit().putString(Prefs.HOST, host).putBoolean(Prefs.PICKED, picked).apply();
                if (control() != null) control().choose();
                navigator.open(new HomePage(navigator));
            }
        };
    }

    /** Makes the page again when the limit's row changes, with the focus where it was. */
    @Override void update() {
        if (shown == limitState()) return;
        View focused = activity.getWindow().getDecorView().findFocus();
        int row = list.indexOfChild(list.getFocusedChild()) - 1;
        SpeakerPage again = new SpeakerPage(navigator);
        navigator.open(again);
        if (row >= 0) again.focus(row); else if (focused != null) focused.requestFocus();
    }

    /** A number for everything that the limit's row depends on. */
    private static int limitState() {
        return speaker() == null ? -2 : speaker().withoutUpnp() ? 1000 + control().limit() : control().limit();
    }

    private View limitRow() {
        Speaker speaker = speaker();
        String name = string(R.string.limit), what = string(R.string.limit_what);
        int limit = control() == null ? -1 : control().limit();
        if (limit < 0) {
            int why = speaker == null ? R.string.service_wait : speaker.sonos ? R.string.unavailable : R.string.sonos_only;
            return locked(name, what, why);
        }
        String now = limit == 100 ? string(R.string.limit_off) : limit + " %";
        if (speaker == null || !speaker.withoutUpnp()) return link(name, what, now, new LimitPage(navigator));
        Row row = row(name, now, null, new Runnable() {
            @Override public void run() {
                notice(R.string.limit_upnp);
                if (control() != null) control().reconnect(); // it may be on again
            }
        });
        Ui.dim(row, true);
        return row;
    }
}
