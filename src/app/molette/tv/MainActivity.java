// SPDX-License-Identifier: MIT
package app.molette.tv;

import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import app.molette.tv.settings.Dial;
import app.molette.tv.settings.Glow;
import app.molette.tv.settings.LeftSide;
import app.molette.tv.settings.Navigator;
import app.molette.tv.settings.Ui;
import app.molette.tv.speaker.Mdns;
import app.molette.tv.speaker.Speakers;
import java.io.File;

/** The settings: the live volume on the left, and one short list at a time on the right. The pages are in settings/. */
public final class MainActivity extends Activity {
    private static final int UPDATE_MS = 200;
    private static final String SWITCHING = "switching";

    /** The app's own + or − has the focus, so holding OK belongs to it. */
    public static boolean onVolume;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Dial dial;
    private Navigator navigator;
    private boolean switching; // to another language

    private final Runnable update = new Runnable() {
        @Override public void run() {
            dial.update();
            navigator.update();
            handler.postDelayed(this, UPDATE_MS);
        }
    };

    public static String version(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException never) {
            return "?";
        }
    }

    @Override protected void attachBaseContext(Context base) { super.attachBaseContext(Lang.wrap(base)); }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Journal.open(new File(getFilesDir(), Journal.FILE));
        Speakers.finder = new Mdns(this);
        Ui ui = new Ui(this);
        LinearLayout root = new LinearLayout(this);
        root.setBackground(new Glow());
        root.setPadding(ui.dp(48), ui.dp(27), ui.dp(48), ui.dp(27)); // the edge that some TVs cut off

        dial = new Dial(this, ui);
        LeftSide side = new LeftSide(this, dial);
        root.addView(side, new LinearLayout.LayoutParams(0, -1, 4));

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setGravity(Gravity.CENTER_VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setFocusable(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.addView(list, new ScrollView.LayoutParams(-1, -2));
        LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0, -1, 5);
        right.leftMargin = ui.dp(48);
        root.addView(scroll, right);
        setContentView(root);

        navigator = new Navigator(this, ui, list, side);
        dial.setNavigator(navigator);
        navigator.start(saved != null && saved.getBoolean(SWITCHING), VolumeService.enabled(this));
    }

    /** Starts again, on the same page. */
    public void languageChanged() {
        if (VolumeService.running != null) VolumeService.running.languageChanged();
        switching = true;
        recreate();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (switching) out.putBoolean(SWITCHING, true);
    }

    @Override public void onBackPressed() {
        if (!navigator.back()) super.onBackPressed();
    }

    @Override protected void onResume() {
        super.onResume();
        View focused = getCurrentFocus();
        onVolume = focused != null && Dial.HOLDABLE.equals(focused.getTag());
        handler.post(update);
    }

    @Override protected void onPause() {
        navigator.pause();
        handler.removeCallbacks(update);
        onVolume = false;
        super.onPause();
    }
}
