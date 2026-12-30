// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.molette.tv.Look;

/** A row of a page: a name, with something about it below and a value on the right. */
final class Row extends LinearLayout {
    final TextView value;

    Row(Ui ui, String name, String about, String value, Runnable action) {
        super(ui.context);
        setGravity(Gravity.CENTER_VERTICAL);
        setMinimumHeight(ui.dp(48));
        setPadding(ui.dp(20), ui.dp(7), ui.dp(20), ui.dp(7));
        ui.pressable(this, action);
        LinearLayout words = ui.column();
        ui.text(words, name, 18, Look.MEDIUM, ui.title);
        if (about != null) ui.text(words, about, 13, Look.REGULAR, ui.soft);
        addView(words, new LayoutParams(0, -2, 1));
        this.value = ui.text(this, value == null ? "" : value, 16, Look.REGULAR, ui.soft);
        this.value.setPadding(ui.dp(16), 0, 0, 0);
    }

    void setValue(String now) { value.setText(now); }

    /** Runs with whether it has the focus, each time that changes. */
    void onFocus(final FocusListener listener) {
        setOnFocusChangeListener(new OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean focused) {
                v.setSelected(focused);
                listener.focused(focused);
            }
        });
    }

    interface FocusListener { void focused(boolean now); }
}
