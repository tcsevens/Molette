// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.os.Build;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.molette.tv.Buttons;
import app.molette.tv.Journal;
import app.molette.tv.Look;
import app.molette.tv.MainActivity;
import app.molette.tv.Prefs;
import app.molette.tv.R;
import app.molette.tv.VolumeService;
import app.molette.tv.overlay.Bar;
import app.molette.tv.overlay.Spot;
import app.molette.tv.speaker.Speaker;
import java.io.IOException;
import java.util.Locale;

/** A QR code that opens the log on a phone, for as long as this page is there. */
final class LogPage extends Page {
    private ImageView code;
    private TextView link;
    private LogServer server;

    LogPage(Navigator navigator) { super(navigator, R.string.log); }

    @Override Page parent() { return new AboutPage(navigator); }

    @Override void build() {
        heading(string(R.string.log_why));
        code = new ImageView(activity);
        code.setBackgroundColor(0xFFFFFFFF);
        code.setContentDescription(string(R.string.log_code));
        LinearLayout.LayoutParams p = ui.size(196, 196);
        p.topMargin = ui.dp(8);
        list.addView(code, p);
        link = ui.text(list, "", 13, Look.REGULAR, Look.SOFT);
        ui.spaceAbove(link, 8);
        row(R.string.log_clear, 0, new Runnable() {
            @Override public void run() {
                Journal.clear();
                navigator.open(new AboutPage(navigator));
            }
        });
        row(R.string.done, 0, opens(new AboutPage(navigator)));
        serve(report() + "\n" + Journal.all());
    }

    @Override void focusStart() { list.getChildAt(list.getChildCount() - 1).requestFocus(); }

    /** Nobody is looking at the code any more. */
    @Override void pause() { navigator.open(new AboutPage(navigator)); }

    @Override void leave() {
        if (server != null) server.close();
        server = null;
    }

    private void serve(final String log) {
        new Thread("log") {
            @Override public void run() {
                LogServer opened = null;
                try {
                    opened = open(log);
                } catch (IOException offline) {
                    // Said below.
                }
                final LogServer ready = opened;
                navigator.handler.post(new Runnable() { @Override public void run() { opened(ready); } });
            }
        }.start();
    }

    private LogServer open(String log) throws IOException {
        String title = string(R.string.app_name) + " " + MainActivity.version(activity);
        return new LogServer(log, activity.getString(R.string.page_title, title), string(R.string.page_note),
                string(R.string.page_get), string(R.string.page_copy), string(R.string.page_copied), string(R.string.page_select),
                string(R.string.page_mail), string(R.string.page_mail_start), string(R.string.page_mail_cut));
    }

    /** Ready is null without a network. */
    private void opened(LogServer ready) {
        if (left) {
            if (ready != null) ready.close();
            return;
        }
        if (ready == null) {
            say(R.string.log_offline, Look.WARM);
            return;
        }
        server = ready;
        code.setImageBitmap(ui.qrCode(ready.url, 196));
        link.setText(ready.url);
    }

    /** What's needed to understand a problem, before the log itself. */
    private String report() {
        Speaker speaker = speaker();
        String service = control() != null ? "running" : VolumeService.enabled(activity) ? "on, not running" : "off";
        StringBuilder b = new StringBuilder();
        b.append(string(R.string.app_name)).append(' ').append(MainActivity.version(activity));
        b.append('\n').append(Build.MANUFACTURER).append(' ').append(Build.MODEL);
        b.append(", Android ").append(Build.VERSION.RELEASE).append(", ").append(Locale.getDefault());
        b.append("\nService: ").append(service);
        b.append("\nSpeaker: ");
        if (speaker == null) b.append("none");
        else {
            int[] modes = control().modes();
            b.append(speaker.model).append(", ").append(speaker.address).append(speaker.withoutUpnp() ? ", local API" : ", UPnP");
            b.append(", modes ").append(modes[0]).append('/').append(modes[1]);
        }
        b.append(", ").append(Prefs.host(activity).isEmpty() ? "automatic" : "fixed address");
        b.append("\nStyle ").append(Bar.style(activity));
        b.append(", place ").append(Spot.BAR.column(activity)).append('/').append(Spot.BAR.row(activity));
        b.append(", number ").append(Bar.number(activity)).append(", mute ").append(Prefs.showsMute(activity));
        b.append(", format ").append(Prefs.isOn(activity, Prefs.FORMAT_NOTE)).append('/').append(Prefs.isOn(activity, Prefs.FORMAT_IN_BAR));
        b.append(", step ").append(Prefs.step(activity)).append("\nButtons:");
        for (String key : Buttons.KEYS) b.append(' ').append(key).append(' ').append(Prefs.of(activity).getInt(key, 0)).append(' ');
        return b.toString().trim() + "\n";
    }
}
