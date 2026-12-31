// SPDX-License-Identifier: MIT
package android.media;

import android.os.Handler;
import java.util.List;

/**
 * The few parts of Android's own class that Molette uses, for the compiler only: they're from Android 8, and the
 * platform it's built against is older. It isn't put in the app.
 */
public class AudioManager {
    public void registerAudioPlaybackCallback(AudioPlaybackCallback callback, Handler handler) {}

    public void unregisterAudioPlaybackCallback(AudioPlaybackCallback callback) {}

    public abstract static class AudioPlaybackCallback {
        public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> playing) {}
    }
}
