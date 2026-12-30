// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

/** The left half of the settings: the {@link Dial}, unless a page puts a picture of its own there. */
public final class LeftSide extends FrameLayout {
    private final Dial dial;
    private View picture;

    public LeftSide(Context c, Dial dial) {
        super(c);
        this.dial = dial;
        addView(dial, new LayoutParams(-1, -1));
    }

    void showDial() {
        if (picture != null) removeView(picture);
        picture = null;
        dial.setVisibility(View.VISIBLE);
    }

    /** Shows a picture until the next page. */
    void show(View v) {
        if (picture != null) removeView(picture);
        picture = v;
        dial.setVisibility(View.GONE);
        addView(v, new LayoutParams(-1, -1));
    }
}
