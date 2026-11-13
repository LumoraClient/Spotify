package dev.lumora.spotify.media;

import java.util.Locale;

/**
 * Connection to the local Spotify app. Every implementation only uses what the operating system offers for media
 * players (Windows media controls, AppleScript on macOS, MPRIS on Linux): no login, no web API, no reading of the
 * Spotify process.
 * <p>
 * All methods are called on the client thread and must not block; slow work runs on the executors passed to the
 * implementation. Results go to the {@link Listener}, also on the client thread.
 */
public interface MediaSource {
    enum Command {
        TOGGLE, NEXT, PREVIOUS
    }

    interface Listener {
        /** New playback state (also {@link PlaybackState#DISCONNECTED} when Spotify was closed). */
        void state(PlaybackState state);

        /** Cover image (PNG or JPEG bytes) of the track with this {@link PlaybackState#trackKey()}. */
        void cover(String trackKey, byte[] image);

        /** Something went wrong (for the log); the source keeps trying. */
        void problem(String message);

        /**
         * Current loudness of Spotify's own sound, 0..1 (peak of the last moment), while the meter is on. Only sources
         * that can measure it call this (Windows: the audio session meter).
         */
        default void level(float peak) {
        }
    }

    /** Starts watching Spotify. */
    void start(Listener listener);

    /** Called every client tick: collect new data without blocking. */
    void poll(long now);

    void command(Command command);

    /** Jumps to the position (milliseconds) in the current track. */
    void seek(long millis);

    /** Switches shuffle on or off (if the app allows it from outside). */
    default void shuffle(boolean on) {
    }

    /** Sets the repeat mode ({@link PlaybackState#REPEAT_OFF}, {@link PlaybackState#REPEAT_TRACK}, {@link PlaybackState#REPEAT_LIST}). */
    default void repeat(String mode) {
    }

    /**
     * Starts or stops measuring Spotify's loudness for the visualizer ({@link Listener#level}); off by default, as it
     * costs a little time. Sources that cannot measure ignore it.
     */
    default void meter(boolean on) {
    }

    /** Whether the app can repeat a single track (else repeat is only on or off, shown as repeating the list). */
    default boolean repeatsTrack() {
        return true;
    }

    /** Whether this source can measure the loudness at all. */
    default boolean canMeter() {
        return false;
    }

    /** Connect again right away (e.g. after the user clicked "retry"). */
    void retry();

    /** Stops watching and ends every helper process. */
    void close();

    /** Operating system family: decides which implementation is used. */
    enum Platform {
        WINDOWS, MAC, LINUX, OTHER;

        public static Platform current() {
            String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            if (os.contains("win")) {
                return WINDOWS;
            }
            if (os.contains("mac") || os.contains("darwin")) {
                return MAC;
            }
            if (os.contains("linux") || os.contains("bsd")) {
                return LINUX;
            }
            return OTHER;
        }
    }
}
