// SPDX-License-Identifier: MIT
package app.molette.tv;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.Handler;
import android.os.SystemClock;
import java.util.List;

/**
 * Notices when an app starts to play something, such as the next video or another channel. Android doesn't say which
 * app or what.
 */
final class Playback extends AudioManager.AudioPlaybackCallback {
    private static final int JUMP_MS = 300; // a shorter silence is a jump in the same video

    interface Listener {
        /** True for something new, and false when nothing plays any more. */
        void changed(boolean playing);
    }

    private final Listener listener;
    private AudioManager audio;
    private int players;
    private long quietSince;

    Playback(Listener listener) { this.listener = listener; }

    void listen(Context context, Handler handler) {
        audio = context.getSystemService(AudioManager.class);
        audio.registerAudioPlaybackCallback(this, handler);
    }

    void stop() { audio.unregisterAudioPlaybackCallback(this); }

    /** With everything that plays now. */
    @Override public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> playing) {
        int now = 0;
        for (AudioPlaybackConfiguration each : playing) if (isMedia(each.getAudioAttributes().getUsage())) now++;
        long time = SystemClock.uptimeMillis();
        boolean more = now > players && (players > 0 || time - quietSince >= JUMP_MS);
        boolean stops = now == 0 && players > 0;
        if (stops) quietSince = time;
        players = now;
        if (more || stops) listener.changed(more);
    }

    /** Not the clicks of the menus. */
    private static boolean isMedia(int usage) {
        return usage == AudioAttributes.USAGE_MEDIA || usage == AudioAttributes.USAGE_UNKNOWN;
    }
}
