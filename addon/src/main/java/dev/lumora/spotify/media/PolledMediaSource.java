package dev.lumora.spotify.media;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.function.Function;

/**
 * Base for systems where the state is fetched with a short command once a second (AppleScript on macOS, D-Bus on
 * Linux). The command runs on a background thread; the cover comes as a picture address from Spotify and is
 * downloaded once per track.
 */
abstract class PolledMediaSource implements MediaSource {
    static final long INTERVAL = 1000;
    static final long TIMEOUT = 3000;

    /** One reading: the state, the address of the cover and the track id Spotify reports (may be empty). */
    record Reading(PlaybackState state, String artUrl, String trackId) {
        static final Reading NONE = new Reading(PlaybackState.DISCONNECTED, "", "");
    }

    protected final ProcessRunner runner;
    private final Executor background;
    private final Executor clientThread;
    private final Function<String, byte[]> download;
    private Listener listener;
    private boolean busy;
    private boolean closed;
    private long nextPoll;
    private String lastArt = "";
    protected String trackId = "";

    PolledMediaSource(ProcessRunner runner, Executor background, Executor clientThread,
                      Function<String, byte[]> download) {
        this.runner = runner;
        this.background = background;
        this.clientThread = clientThread;
        this.download = download;
    }

    /** Reads the state; blocking, runs on the background thread. {@code now} is the time of the reading. */
    abstract Reading read(long now);

    /** Command line for play/pause, next or previous. */
    abstract List<String> commandLine(Command command);

    /** Command line to jump to a position, or {@code null} if not possible. */
    abstract List<String> seekLine(long millis);

    @Override
    public void start(Listener listener) {
        this.listener = listener;
        this.nextPoll = 0;
    }

    @Override
    public void poll(long now) {
        if (closed || listener == null || busy || now < nextPoll) {
            return;
        }
        busy = true;
        nextPoll = now + INTERVAL;
        background.execute(() -> {
            Reading r;
            try {
                r = read(System.currentTimeMillis());
            } catch (RuntimeException e) {
                r = Reading.NONE;
            }
            Reading reading = r == null ? Reading.NONE : r;
            clientThread.execute(() -> {
                busy = false;
                apply(reading);
            });
        });
    }

    void apply(Reading reading) {
        if (closed) {
            return;
        }
        trackId = reading.trackId();
        PlaybackState state = reading.state();
        // every reading is passed on, even an unchanged one: it corrects a control click that had no effect
        listener.state(state);
        String art = reading.artUrl();
        if (state.hasTrack() && !art.isEmpty() && !Objects.equals(art, lastArt)) {
            lastArt = art;
            String key = state.trackKey();
            background.execute(() -> {
                byte[] image = download.apply(art);
                if (image != null) {
                    clientThread.execute(() -> {
                        if (!closed) {
                            listener.cover(key, image);
                        }
                    });
                }
            });
        }
    }

    private void run(List<String> line) {
        if (line == null || closed) {
            return;
        }
        background.execute(() -> {
            runner.run(line, TIMEOUT);
            // read the new state right away
            clientThread.execute(() -> nextPoll = 0);
        });
    }

    @Override
    public void command(Command command) {
        run(commandLine(command));
    }

    @Override
    public void seek(long millis) {
        run(seekLine(Math.max(0, millis)));
    }

    /** Command line that switches shuffle, {@code null} if this system cannot. */
    List<String> shuffleLine(boolean on) {
        return null;
    }

    /** Command line that sets the repeat mode, {@code null} if this system cannot. */
    List<String> repeatLine(String mode) {
        return null;
    }

    @Override
    public void shuffle(boolean on) {
        run(shuffleLine(on));
    }

    @Override
    public void repeat(String mode) {
        run(repeatLine(mode));
    }

    @Override
    public void retry() {
        nextPoll = 0;
    }

    @Override
    public void close() {
        closed = true;
    }

    /** Whole number from a text, {@code fallback} if it is none. */
    static long number(String s, long fallback) {
        if (s == null) {
            return fallback;
        }
        try {
            String t = s.trim();
            int dot = t.indexOf('.');
            return Long.parseLong(dot >= 0 ? t.substring(0, dot) : t);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
