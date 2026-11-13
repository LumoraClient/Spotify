package dev.lumora.spotify.media;

/**
 * What Spotify is playing, as reported by a {@link MediaSource}. Immutable; a new instance arrives with every
 * change.
 *
 * @param connected  Spotify is running and was found
 * @param title      track title ("" if unknown)
 * @param artist     artist(s) ("" if unknown)
 * @param album      album ("" if unknown)
 * @param playing    playback is running (not paused)
 * @param position   position in milliseconds at {@code positionAt}, -1 if unknown
 * @param length     track length in milliseconds, 0 if unknown
 * @param positionAt local wall clock ({@link System#currentTimeMillis()}) at which {@code position} was valid
 * @param shuffle    shuffle on or off, {@code null} if the app does not say (or cannot shuffle from outside)
 * @param repeat     {@link #REPEAT_OFF}, {@link #REPEAT_TRACK}, {@link #REPEAT_LIST}, or "" if the app does not say
 */
public record PlaybackState(boolean connected, String title, String artist, String album, boolean playing,
                            long position, long length, long positionAt, Boolean shuffle, String repeat) {
    public static final String REPEAT_OFF = "none";
    public static final String REPEAT_TRACK = "track";
    public static final String REPEAT_LIST = "list";
    public static final PlaybackState DISCONNECTED = new PlaybackState(false, "", "", "", false, -1, 0, 0);

    public PlaybackState {
        title = title == null ? "" : title.trim();
        artist = artist == null ? "" : artist.trim();
        album = album == null ? "" : album.trim();
        length = Math.max(0, length);
        repeat = REPEAT_OFF.equals(repeat) || REPEAT_TRACK.equals(repeat) || REPEAT_LIST.equals(repeat) ? repeat : "";
    }

    /** Without shuffle and repeat information. */
    public PlaybackState(boolean connected, String title, String artist, String album, boolean playing, long position,
                         long length, long positionAt) {
        this(connected, title, artist, album, playing, position, length, positionAt, null, "");
    }

    /** The app reports shuffle (and can switch it from outside). */
    public boolean knowsShuffle() {
        return shuffle != null;
    }

    /** The app reports the repeat mode. */
    public boolean knowsRepeat() {
        return !repeat.isEmpty();
    }

    /** Copy with shuffle and repeat. */
    public PlaybackState withModes(Boolean shuffle, String repeat) {
        return new PlaybackState(connected, title, artist, album, playing, position, length, positionAt, shuffle, repeat);
    }

    /** Next repeat mode after a click: off, list, track, off. */
    public static String nextRepeat(String repeat) {
        return switch (repeat) {
            case REPEAT_LIST -> REPEAT_TRACK;
            case REPEAT_TRACK -> REPEAT_OFF;
            default -> REPEAT_LIST;
        };
    }

    /** Spotify runs and plays (or paused) a known track. */
    public boolean hasTrack() {
        return connected && !title.isEmpty();
    }

    public boolean hasPosition() {
        return hasTrack() && position >= 0 && length > 0;
    }

    /** Position at {@code now}: moves on while playing, never past the end of the track. */
    public long position(long now) {
        if (!hasPosition()) {
            return 0;
        }
        long p = playing ? position + Math.max(0, now - positionAt) : position;
        return Math.max(0, Math.min(p, length));
    }

    /** Progress 0..1 at {@code now}. */
    public float progress(long now) {
        return hasPosition() ? (float) position(now) / length : 0f;
    }

    /** Same track (title, artist and album), regardless of position and playback. */
    public boolean sameTrack(PlaybackState other) {
        return other != null && title.equals(other.title) && artist.equals(other.artist) && album.equals(other.album);
    }

    /** Key that identifies the track, e.g. for the cover cache. */
    public String trackKey() {
        return title + '\u0000' + artist + '\u0000' + album;
    }

    /** Copy with another playback flag, the position frozen or moving on from {@code now}. */
    public PlaybackState withPlaying(boolean playing, long now) {
        if (playing == this.playing) {
            return this;
        }
        return new PlaybackState(connected, title, artist, album, playing, hasPosition() ? position(now) : position,
                length, now, shuffle, repeat);
    }

    /** {@code m:ss} for a time in milliseconds. */
    public static String time(long millis) {
        long s = Math.max(0, millis) / 1000;
        return String.format("%d:%02d", s / 60, s % 60);
    }
}
