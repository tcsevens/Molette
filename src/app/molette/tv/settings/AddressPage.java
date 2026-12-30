// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.text.InputType;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;
import app.molette.tv.Look;
import app.molette.tv.Prefs;
import app.molette.tv.R;
import app.molette.tv.speaker.Speaker;
import app.molette.tv.speaker.Speakers;
import java.io.IOException;

/** Types in a Sonos's IP address. */
final class AddressPage extends Page {
    private EditText field;
    private int checks; // so that only the latest one counts

    AddressPage(Navigator navigator) { super(navigator, R.string.ip); }

    @Override Page parent() { return new SpeakerPage(navigator); }

    @Override void build() {
        heading(string(R.string.ip_why));
        String now = Prefs.host(activity);
        field = new EditText(activity);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setText(now.startsWith("http") ? "" : now);
        field.setHint("192.168.1.50");
        field.setSelection(field.length());
        field.setTextSize(24);
        field.setTypeface(Look.REGULAR);
        field.setTextColor(Look.TEXT);
        field.setHintTextColor(Look.FAINT);
        field.setBackground(Ui.whenFocused(ui.shape(Look.CARD, 2, Look.FOCUS), ui.shape(Look.CARD)));
        field.setPadding(ui.dp(20), ui.dp(14), ui.dp(20), ui.dp(14));
        field.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int action, KeyEvent e) {
                if (action == EditorInfo.IME_ACTION_DONE) check();
                return false; // the keyboard still closes
            }
        });
        list.addView(field, ui.below());
        row(R.string.check, 0, new Runnable() { @Override public void run() { check(); } });
    }

    @Override void focusStart() { field.requestFocus(); }

    /** Saves the address only if a speaker answers there. */
    private void check() {
        final String host = field.getText().toString().trim();
        if (!Speakers.isAddress(host)) {
            say(R.string.ip_bad, Look.WARM);
            return;
        }
        say(R.string.checking, Look.SOFT);
        final int mine = ++checks;
        new Thread("check") {
            @Override public void run() {
                final boolean ok = answers(host);
                navigator.handler.post(new Runnable() {
                    @Override public void run() {
                        if (left || mine != checks) return;
                        if (ok) SpeakerPage.choose(navigator, host, false).run(); else say(R.string.ip_none, Look.WARM);
                    }
                });
            }
        }.start();
    }

    private static boolean answers(String host) {
        try {
            Speaker there = Speakers.open(host);
            there.volume();
            there.close();
            return true;
        } catch (IOException silent) {
            return false;
        }
    }
}
