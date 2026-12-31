// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import app.molette.tv.Lang;
import app.molette.tv.MainActivity;
import app.molette.tv.Prefs;
import app.molette.tv.R;
import app.molette.tv.overlay.Bar;
import app.molette.tv.overlay.Spot;
import app.molette.tv.speaker.Speaker;

/** What the bar looks like and where it goes, and the language. */
final class DisplayPage extends Page {
    static final int LANGUAGE_ROW = 6;

    private Preview preview;

    DisplayPage(Navigator navigator) { super(navigator, R.string.display); }

    @Override void build() {
        heading(null);
        preview = new Preview(navigator, Preview.BAR);
        String style = activity.getResources().getStringArray(R.array.styles)[Bar.style(activity)];
        link(string(R.string.style), null, style, new StylePage(navigator));
        link(string(R.string.position), null, Spot.BAR.label(activity), new PositionPage(navigator, Spot.BAR));
        toggle(string(R.string.number), null, Prefs.NUMBER, R.string.shown, R.string.hidden);
        if (lacks(Speaker.NIGHT) && lacks(Speaker.VOICE)) locked(string(R.string.ring), null, R.string.exclusive);
        else {
            String now = string(Prefs.isOn(activity, Prefs.RING_IN_BAR) ? R.string.shown : R.string.hidden);
            link(string(R.string.ring), null, now, new RingPage(navigator));
        }
        Row mute = toggle(string(R.string.mute), string(R.string.show_mute), Prefs.SHOW_MUTE, R.string.yes, R.string.no);
        mute.onFocus(new Row.FocusListener() {
            @Override public void focused(boolean now) {
                if (!left) preview.tryMute(now);
            }
        });
        String format = string(R.string.format);
        if (lacks(Speaker.NIGHT) && lacks(Speaker.VOICE)) locked(format, null, R.string.exclusive);
        else if (speaker() != null && speaker().withoutUpnp()) needsUpnp(format, null);
        else link(format, null, string(FormatPage.summary(activity)), new FormatPage(navigator));
        String language = activity.getResources().getStringArray(R.array.languages)[Lang.which(activity)];
        row(string(R.string.language), null, language, new Runnable() { @Override public void run() { nextLanguage(); } });
    }

    @Override void focusStart() { focus(navigator.lastRow(this)); }

    @Override void update() { preview.update(); }

    @Override void toggled() { preview.draw(); }

    private void nextLanguage() {
        String next = Lang.ALL[(Lang.which(activity) + 1) % Lang.ALL.length];
        Prefs.of(activity).edit().putString(Prefs.LANGUAGE, next).apply();
        ((MainActivity) activity).languageChanged();
    }
}
