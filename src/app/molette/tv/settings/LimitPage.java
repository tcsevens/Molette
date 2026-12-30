// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.widget.TextView;
import app.molette.tv.Look;
import app.molette.tv.R;
import app.molette.tv.SpeakerControl;
import app.molette.tv.speaker.Speaker;

/** How loud 100 is, kept by the speaker. Nothing changes before Apply. */
final class LimitPage extends Page {
    private static final int STEP = 5, NONE = 100;

    private int chosen; // not applied yet
    private LimitView scales;
    private Row pick, apply, remove;
    private TextView about; // what it will do, or did

    LimitPage(Navigator navigator) { super(navigator, R.string.limit); }

    @Override Page parent() { return new SpeakerPage(navigator); }

    @Override void build() {
        heading(string(R.string.limit_why));
        scales = new LimitView(activity);
        navigator.side.show(scales);
        SpeakerControl control = control();
        if (control != null) control.forgetRefusedLimit();
        chosen = suggestion(control);
        pick = row(string(R.string.limit_row), string(R.string.limit_keys), "", new Runnable() {
            @Override public void run() { choose(chosen >= NONE ? STEP : chosen + STEP); }
        });
        adjustable(pick, new Adjuster() {
            @Override public void adjust(int direction) { choose(chosen + direction * STEP); }
        });
        pick.value.setTextSize(20);
        apply = row(R.string.limit_apply, 0, new Runnable() { @Override public void run() { apply(); } });
        remove = row(R.string.limit_remove, 0, new Runnable() {
            @Override public void run() {
                choose(NONE);
                apply();
            }
        });
        about = ui.text(list, "", 14, Look.REGULAR, Look.SOFT);
        about.setLineSpacing(ui.dp(3), 1);
        about.setMinLines(2);
        about.setPadding(ui.dp(4), ui.dp(12), ui.dp(4), 0);
        update();
    }

    @Override void focusStart() { focus(0); }

    /** The limit there is, or one that suits the volume being used. */
    private static int suggestion(SpeakerControl control) {
        if (control == null || control.limit() < 0) return NONE;
        if (control.limit() < NONE) return control.limit();
        return control.volume() <= 15 ? 25 : 50;
    }

    private void choose(int to) {
        chosen = Math.max(STEP, Math.min(NONE, to));
        if (control() != null) control().forgetRefusedLimit();
        update();
    }

    private void apply() {
        if (control() != null) control().setLimit(chosen);
    }

    @Override void update() {
        SpeakerControl control = control();
        boolean connected = speaker() != null, noUpnp = connected && speaker().withoutUpnp();
        boolean can = connected && !noUpnp && control.limit() > 0;
        boolean done = can && !control.limiting() && control.limit() == chosen;
        int now = can ? control.limit() : NONE, volume = can ? Math.max(0, control.volume()) : 0;
        scales.set(Speaker.same(volume, now, NONE), Speaker.same(volume, now, chosen), chosen);
        pick.setValue("‹  " + chosen + " %  ›");
        apply.setValue(can && control.limiting() ? "…" : done ? string(R.string.limit_ok) : "");
        if (apply.isEnabled() != can) Ui.able(apply, can);
        // Not while it has the focus, which would jump away.
        boolean removable = can && (now < NONE || remove.isFocused());
        if (remove.isEnabled() != removable) Ui.able(remove, removable);

        if (noUpnp) tell(R.string.limit_upnp, Look.WARM);
        else if (!can) tell(R.string.no_answer, Look.WARM);
        else if (control.limitRefused()) tell(R.string.refused_why, Look.WARM);
        else if (done) tell(chosen == NONE ? R.string.limit_none_now : R.string.limit_kept, Look.GOOD);
        else if (volume * now > chosen * 100) tell(R.string.limit_lower, Look.WARM);
        else tell(R.string.limit_all, Look.SOFT);
    }

    private void tell(int what, int color) {
        about.setText(string(what));
        about.setTextColor(color);
    }
}
