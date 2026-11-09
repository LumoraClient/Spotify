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
    }

    /** Starts watching Spotify. */
    void start(Listener listener);

    /** Called every client tick: collect new data without blocking. */
    void poll(long now);

    void command(Command command);

    /** Jumps to the position (milliseconds) in the current track. */
    void seek(long millis);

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
