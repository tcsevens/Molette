// SPDX-License-Identifier: MIT
package app.molette.tv.speaker;

/** The sound that a Sonos gets from the TV, such as Dolby Atmos or stereo. */
public final class Format {
    /** Who made it, for the logo. */
    public static final int NOBODY = 0, DOLBY = 1, DTS = 2;

    public static final Format ATMOS = new Format(DOLBY, "Atmos", "");

    public final int maker;
    /** Such as TrueHD, or "" when the logo says it all. */
    public final String codec;
    /** Such as 5.1, or "" if it isn't known. */
    public final String channels;

    private Format(int maker, String codec, String channels) {
        this.maker = maker;
        this.codec = codec;
        this.channels = channels;
    }

    /**
     * Reads the number that a Sonos calls HTAudioIn. Its lower half is the codec, and above it, from the top, are the
     * channels around, the subwoofer and the ones above. SoCo, https://github.com/SoCo/SoCo, has the same list.
     *
     * @return null without any sound, or for one that isn't known
     */
    public static Format of(int code) {
        int around = code >>> 24, sub = code >> 20 & 15;
        String channels = around == 0 ? "" : around + "." + sub;
        switch (code & 0xFFFF) {
            case 2: return new Format(NOBODY, "PCM", around == 0 ? "2.0" : channels);
            case 7: return new Format(DOLBY, "", "2.0"); // this one and the next are from before it counted channels
            case 18: return new Format(DOLBY, "", "5.1");
            case 56: case 57: return new Format(DOLBY, "", channels);
            case 58: return new Format(DOLBY, "Digital+", channels);
            case 59: case 61: case 63: return ATMOS; // in Dolby Digital+, in TrueHD, and as Apple TV and consoles send it
            case 60: return new Format(DOLBY, "TrueHD", channels);
            case 62: return new Format(DOLBY, "PCM", channels);
            case 64: return new Format(NOBODY, "AAC", channels);
            case 65: case 66: case 67: return new Format(DTS, "", channels);
            default: return null;
        }
    }

    public boolean isAtmos() { return codec.equals("Atmos"); }

    public boolean isStereo() { return maker == NOBODY && channels.equals("2.0"); }

    /** For the log. */
    @Override public String toString() {
        String name = (maker == DOLBY ? "Dolby " : maker == DTS ? "DTS " : "") + codec;
        return (name.trim() + " " + channels).trim();
    }

    @Override public boolean equals(Object other) { return other instanceof Format && other.toString().equals(toString()); }

    @Override public int hashCode() { return toString().hashCode(); }
}
