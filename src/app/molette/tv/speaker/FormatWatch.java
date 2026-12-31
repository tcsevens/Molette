// SPDX-License-Identifier: MIT
package app.molette.tv.speaker;

/**
 * Follows the sound format from one look at the speaker to the next, and decides when it's worth telling. Between two
 * videos a box often sends stereo or silence for a moment, which isn't. Times are in milliseconds.
 */
public final class FormatWatch {
    private static final int SURE_MS = 200; // a new format has to stay for this long
    private static final int SETTLE_MS = 1500; // and longer if it may only be what's between two videos
    private static final int HOLD_MS = 10000; // after a video stops: what the box sends then isn't told
    private static final int NO_SOUND_MS = 20000; // after a video starts: gives up
    private static final int AGAIN_MS = 8000; // between two times for the same format, unless another video started

    private int code = -1, seen = -1; // the one that's sure, and the one of the last look. -1 before the first.
    private long seenSince, started, stopped, toldAt; // 0 for never, or when it doesn't matter any more
    private boolean playing, moved, waiting; // moved: the format changed since the last video. Waiting: it wasn't told yet.
    private Format told;

    /** For another speaker. */
    public void reset() {
        code = seen = -1;
        waiting = false;
        told = null;
    }

    /** An app on the box plays something new. */
    public void videoStarted(long now) {
        if (stopped == 0) moved = false; // straight from one to the other
        started = now;
        stopped = 0;
        playing = true;
    }

    public void videoStopped(long now) {
        stopped = now;
        started = 0;
        playing = moved = false;
    }

    /** The last one that was sure, or null without sound. */
    public Format format() { return code < 0 ? null : Format.of(code); }

    /** Takes what the speaker just said, and returns whether the format changed. */
    public boolean look(int now, long time) {
        if (now != seen) {
            seen = now;
            seenSince = time;
        }
        if (now == code || code >= 0 && time - seenSince < SURE_MS) return false;
        if (code < 0) told = Format.of(now); // the first one isn't news
        else moved = waiting = true;
        code = now;
        return true;
    }

    /** After a look: whether to tell the format now. Every: also if it's the same for another video. */
    public boolean tells(boolean every, long time) {
        Format now = format();
        if (stopped != 0 && time - stopped < HOLD_MS) waiting = false;
        if (started != 0 && time - started >= NO_SOUND_MS) started = 0;
        if (now == null || seen != code || started == 0 && !waiting) return false;
        boolean settled = time - Math.max(seenSince, started) >= SETTLE_MS;
        if (!settled && (now.isStereo() || !moved && started != 0)) return false;
        boolean again = every && (started != 0 || time - toldAt >= AGAIN_MS), news = again || !now.equals(told);
        waiting = false;
        started = 0;
        if (!news) return false;
        told = now;
        toldAt = time;
        return true;
    }

    /** How long to wait for the next look. */
    public int next(long time) {
        if (started != 0 || seen != code || waiting) return 250;
        if (stopped != 0 && time - stopped < HOLD_MS) return 500;
        return playing ? 1000 : 2000;
    }
}
