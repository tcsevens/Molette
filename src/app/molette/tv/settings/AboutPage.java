// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.molette.tv.Look;
import app.molette.tv.MainActivity;
import app.molette.tv.R;

/** The version, where to find and support the app, and its log. */
final class AboutPage extends Page {
    private static final String HOMEPAGE = "github.com/tcsevens/Molette", SUPPORT = "ko-fi.com/tcsevens";

    AboutPage(Navigator navigator) { super(navigator, R.string.about); }

    @Override void build() {
        heading(null);
        navigator.side.show(app());
        list.addView(help(), ui.below());
        link(string(R.string.log), string(R.string.log_about), null, new LogPage(navigator));
        link(string(R.string.licence), null, "MIT", new TextPage(navigator, R.string.licence, R.string.licence_text));
        link(string(R.string.privacy), null, null, new TextPage(navigator, R.string.privacy, R.string.privacy_text));
    }

    /** The first row is only to read. */
    @Override void focusStart() { focus(Math.max(1, navigator.lastRow(this))); }

    private View app() {
        LinearLayout all = ui.column();
        all.setGravity(Gravity.CENTER);
        ImageView icon = new ImageView(activity);
        icon.setImageResource(R.drawable.icon);
        all.addView(icon, ui.size(132, 132));
        ui.spaceAbove(ui.text(all, string(R.string.app_name), 28, Look.MEDIUM, Look.TEXT), 20);
        ui.text(all, activity.getString(R.string.version, MainActivity.version(activity)), 16, Look.REGULAR, Look.SOFT);
        TextView what = ui.text(all, string(R.string.tagline), 15, Look.REGULAR, Look.SOFT);
        what.setGravity(Gravity.CENTER);
        what.setMaxWidth(ui.dp(280));
        ui.spaceAbove(what, 14);
        return all;
    }

    private View help() {
        LinearLayout card = new LinearLayout(activity);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        card.setBackground(ui.shape(Look.CARD));
        ImageView code = new ImageView(activity);
        code.setBackgroundColor(0xFFFFFFFF);
        code.setImageBitmap(ui.qrCode("https://" + HOMEPAGE, 132));
        code.setContentDescription(HOMEPAGE);
        card.addView(code, ui.size(132, 132));
        LinearLayout words = ui.column();
        words.setPadding(ui.dp(18), 0, 0, 0);
        ui.text(words, activity.getString(R.string.help, string(R.string.app_name)), 18, Look.MEDIUM, Look.TEXT);
        ui.spaceAbove(ui.text(words, string(R.string.help_how), 14, Look.REGULAR, Look.SOFT), 5);
        ui.spaceAbove(ui.text(words, HOMEPAGE + "\n" + SUPPORT, 14, Look.REGULAR, Look.TEXT), 7);
        card.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        return card;
    }
}
