// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import app.molette.tv.Look;
import app.molette.tv.Prefs;
import app.molette.tv.R;
import app.molette.tv.VolumeService;
import app.molette.tv.overlay.BadgeView;

/** The round for the sound modes, in the bar and on its own. */
final class RingPage extends Page {
    private static final int[] SPOTS = {R.string.top, R.string.bottom, R.string.at_bar}; // as in BadgeView

    private Preview preview;

    RingPage(Navigator navigator) { super(navigator, R.string.ring); }

    @Override Page parent() { return new DisplayPage(navigator); }

    @Override void build() {
        heading(string(R.string.ring_why));
        preview = new Preview(navigator, true);
        Row inBar = toggle(string(R.string.ring_bar), null, Prefs.RING_IN_BAR, R.string.shown, R.string.hidden);
        Row holdOk = toggle(string(R.string.hold_ok), string(R.string.hold_ok_why), Prefs.HOLD_OK, R.string.on, R.string.off);
        final Row[] alone = new Row[3];
        alone[0] = row(string(R.string.ring_alone), null, string(SPOTS[BadgeView.spot(activity)]), new Runnable() {
            @Override public void run() {
                int next = (BadgeView.spot(activity) + 1) % SPOTS.length;
                change(Prefs.RING_SPOT, next, alone[0], string(SPOTS[next]));
            }
        });
        alone[1] = row(string(R.string.clear), null, BadgeView.clear(activity) + " %", new Runnable() {
            @Override public void run() {
                int next = clearer();
                change(Prefs.RING_CLEAR, next, alone[1], next + " %");
            }
        });
        alone[2] = row(R.string.demo, R.string.demo_why, new Runnable() { @Override public void run() { demo(); } });
        previewOnFocus(false, inBar, holdOk);
        previewOnFocus(true, alone);
    }

    @Override void focusStart() { focus(0); }

    @Override void update() { preview.update(); }

    @Override void toggled() { preview.draw(); }

    private void change(String key, int to, Row row, String shown) {
        Prefs.of(activity).edit().putInt(key, to).apply();
        row.setValue(shown);
        preview.draw();
    }

    /** The next step of transparency, and after the last one the first. */
    private int clearer() {
        for (int each : BadgeView.CLEAR) if (each > BadgeView.clear(activity)) return each;
        return BadgeView.CLEAR[0];
    }

    private void demo() {
        if (VolumeService.running == null) say(R.string.service_first, Look.WARM); else VolumeService.running.overlay.demo();
    }

    /** Shows the round in the bar or on its own, whichever the row in focus is about. */
    private void previewOnFocus(final boolean alone, Row... rows) {
        for (Row row : rows) {
            row.onFocus(new Row.FocusListener() {
                @Override public void focused(boolean now) {
                    if (now && !left) preview.alone(alone);
                }
            });
        }
    }
}
