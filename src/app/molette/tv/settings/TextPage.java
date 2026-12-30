// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import app.molette.tv.R;

/** A text to read: the license, or what the app does with data. */
final class TextPage extends Page {
    private final int text;

    TextPage(Navigator navigator, int title, int text) {
        super(navigator, title);
        this.text = text;
    }

    @Override Page parent() { return new AboutPage(navigator); }

    @Override void build() {
        heading(string(text));
        row(R.string.back, 0, opens(new AboutPage(navigator)));
    }

    @Override void focusStart() { focus(0); }
}
