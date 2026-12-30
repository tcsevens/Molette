// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import app.molette.tv.Prefs;
import app.molette.tv.R;
import app.molette.tv.speaker.Speaker;
import app.molette.tv.speaker.Speakers;
import java.util.List;

/** Looks for every speaker on the network, then lists them to choose from. */
final class SearchPage extends Page {
    private final List<Speaker> found; // null while still searching

    SearchPage(Navigator navigator) { this(navigator, null); }

    private SearchPage(Navigator navigator, List<Speaker> found) {
        super(navigator, R.string.by_hand);
        this.found = found;
    }

    @Override Page parent() { return new SpeakerPage(navigator); }

    @Override void build() {
        heading(string(found == null ? R.string.looking : found.isEmpty() ? R.string.none_found : R.string.choose_fixes));
        if (found == null) {
            row(R.string.back, 0, opens(new SpeakerPage(navigator)));
            search();
            return;
        }
        for (Speaker s : found) {
            boolean used = s.address.equals(Prefs.host(activity));
            row(s.name, s.sonos ? about(s) : s.model + "  ·  " + string(R.string.experimental), used ? "✓" : "",
                    SpeakerPage.choose(navigator, s.address, true));
        }
        row(R.string.again, 0, opens(new SearchPage(navigator)));
    }

    @Override void focusStart() { focus(0); }

    private String about(Speaker s) {
        return s.address + (s.withoutUpnp() ? "  ·  " + string(R.string.no_upnp) : "")
                + (s.forTv() ? "  ·  " + string(R.string.for_tv) : "");
    }

    private void search() {
        new Thread("search") {
            @Override public void run() {
                final List<Speaker> all = Speakers.list(true);
                navigator.handler.post(new Runnable() {
                    @Override public void run() { if (!left) navigator.open(new SearchPage(navigator, all)); }
                });
            }
        }.start();
    }
}
