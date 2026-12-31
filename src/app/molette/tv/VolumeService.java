// SPDX-License-Identifier: MIT
package app.molette.tv;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Resources;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import app.molette.tv.overlay.Overlay;
import app.molette.tv.speaker.Mdns;
import app.molette.tv.speaker.Speakers;
import java.io.File;

/**
 * The accessibility service, which Android keeps running. That kind of service is what may draw over other apps and
 * receive the remote's keys. It only puts the parts together: {@link SpeakerControl} talks to the speaker,
 * {@link Overlay} draws, and {@link Keys} decides what the keys do.
 *
 * <p>Its name and package can't change: Android would take it for another service, and turn it off on an update.
 */
public final class VolumeService extends AccessibilityService {
    /** The service while it's on, or null. */
    public static volatile VolumeService running;

    private final Handler ui = new Handler(Looper.getMainLooper());
    public final Overlay overlay = new Overlay(this, ui);
    public final SpeakerControl control = new SpeakerControl(this, ui, overlay);
    public final Keys keys = new Keys(this, ui, control, overlay);
    private final Playback playback = new Playback(new Playback.Listener() {
        @Override public void changed(boolean playing) { control.videoChanged(playing); }
    });
    private Resources translated; // in the language chosen, or null for the TV's own

    private final BroadcastReceiver screenOn = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            keys.screenTurnedOn();
            control.reconnect();
        }
    };

    /** Whether the person turned it on. Android may still be starting it. */
    public static boolean enabled(Context c) {
        if (running != null) return true;
        ComponentName us = new ComponentName(c, VolumeService.class);
        String on = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (on != null) for (String each : on.split(":")) if (us.equals(ComponentName.unflattenFromString(each))) return true;
        return false;
    }

    @Override protected void onServiceConnected() {
        if (control.started()) return;
        control.start();
        registerReceiver(screenOn, new IntentFilter(Intent.ACTION_SCREEN_ON));
        running = this;
        playback.listen(this, ui);
        Journal.open(new File(getFilesDir(), Journal.FILE));
        languageChanged();
        Journal.add("Service started");
        Speakers.finder = new Mdns(this);
        control.reconnect();
    }

    @Override protected boolean onKeyEvent(KeyEvent e) { return keys.onKey(e); }

    @Override public Resources getResources() { return translated != null ? translated : super.getResources(); }

    /** Follows the language chosen in the settings. */
    public void languageChanged() { translated = Lang.which(this) == 0 ? null : Lang.wrap(getBaseContext()).getResources(); }

    @Override public void onDestroy() {
        Journal.add("Service stopped");
        running = null;
        ui.removeCallbacksAndMessages(null);
        overlay.removeAll();
        if (control.started()) {
            unregisterReceiver(screenOn);
            playback.stop();
            control.stop();
        }
        super.onDestroy();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {}

    @Override public void onInterrupt() {}
}
