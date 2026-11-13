package dev.lumora.spotify;

import dev.lumora.spotify.media.Artwork;
import dev.lumora.spotify.media.Cover;
import dev.lumora.spotify.media.MediaSource;
import dev.lumora.spotify.media.PlaybackState;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Current Spotify state for the widgets: forwards ticks to the {@link MediaSource}, keeps the latest state and
 * cover, and answers control clicks right away (the real state follows a moment later). Client thread only.
 */
public final class SpotifyService implements MediaSource.Listener {
    /** Side length of the cover in cells (one cell per GUI pixel of the widget). */
    public static final int COVER_SIZE = 34;
    private static final int CACHE = 8;
    static final long HOLD_MILLIS = 1500;

    private final Supplier<MediaSource> factory;
    private final Executor background;
    private final Executor clientThread;
    private final Consumer<String> log;
    private final Map<String, Artwork> covers = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Artwork> eldest) {
            return size() > CACHE;
        }
    };
    private Consumer<PlaybackState> trackListener = s -> { };
    private MediaSource source;
    private PlaybackState state = PlaybackState.DISCONNECTED;
    private Artwork artwork;
    /** Loudness of Spotify (0..1) as last measured, and when. */
    private float peak;
    private float smoothed;
    private long peakAt;
    private long loudAt;
    /** When a widget last asked for the loudness (the meter runs only while one does). */
    private long levelWantedAt = Long.MIN_VALUE / 2;
    private boolean meterOn;
    private long clock;
    /** After a click the app needs a moment; until then its old state is not shown again. */
    private long holdUntil;
    private PlaybackState held;

    public SpotifyService(Supplier<MediaSource> factory, Executor background, Executor clientThread,
                          Consumer<String> log) {
        this.factory = factory;
        this.background = background;
        this.clientThread = clientThread;
        this.log = log;
    }

    /** Called when a new track starts (not on pause/resume or a jump). */
    public void onTrackChange(Consumer<PlaybackState> listener) {
        this.trackListener = listener;
    }

    public boolean running() {
        return source != null;
    }

    public void start() {
        if (source != null) {
            return;
        }
        MediaSource s = factory.get();
        if (s == null) {
            log.accept("Spotify is not supported on this system");
            return;
        }
        source = s;
        s.start(this);
    }

    public void stop() {
        MediaSource s = source;
        source = null;
        if (s != null) {
            s.close();
        }
        state = PlaybackState.DISCONNECTED;
        artwork = null;
        meterOn = false;
    }

    public void tick(long now) {
        clock = now;
        MediaSource s = source;
        if (s != null) {
            s.poll(now);
            boolean want = now - levelWantedAt < 1500 && state.hasTrack();
            if (want != meterOn) {
                meterOn = want;
                s.meter(want);
            }
        }
    }

    public PlaybackState state() {
        return state;
    }

    /** Cover of the current track as cells of one GUI pixel ({@link #COVER_SIZE}), {@code null} while none is known. */
    public Cover cover() {
        Artwork a = artwork;
        return a == null ? null : a.grid(COVER_SIZE);
    }

    /** Cover of the current track in full size, {@code null} while none is known. */
    public Artwork artwork() {
        return artwork;
    }

    @Override
    public void state(PlaybackState incoming) {
        PlaybackState previous = state;
        PlaybackState next = incoming;
        if (held != null && clock() < holdUntil && incoming.sameTrack(held)) {
            next = held;
        } else {
            held = null;
        }
        state = next;
        if (!next.sameTrack(previous) || !next.hasTrack()) {
            artwork = next.hasTrack() ? covers.get(next.trackKey()) : null;
            if (next.hasTrack()) {
                trackListener.accept(next);
            }
        }
    }

    @Override
    public void cover(String trackKey, byte[] image) {
        background.execute(() -> {
            Artwork decoded = Artwork.decode(image);
            clientThread.execute(() -> {
                if (decoded == null) {
                    log.accept("could not read the cover picture");
                    return;
                }
                covers.put(trackKey, decoded);
                if (state.hasTrack() && state.trackKey().equals(trackKey)) {
                    artwork = decoded;
                }
            });
        });
    }

    @Override
    public void problem(String message) {
        log.accept(message);
    }

    @Override
    public void level(float value) {
        long now = clock();
        peak = Math.max(0f, Math.min(1f, value));
        peakAt = now;
        if (peak > 0.01f) {
            loudAt = now;
        }
        // quick up, slow down (like a level meter)
        smoothed = peak > smoothed ? peak : smoothed * 0.82f + peak * 0.18f;
    }

    /** A widget shows the visualizer: keeps the meter running for another moment. */
    public void wantLevel(long now) {
        levelWantedAt = now;
    }

    /**
     * Spotify's loudness 0..1 at {@code now} if it is really measured (Windows, Spotify plays on the default sound
     * device and is not silent), else -1: then the visualizer moves on its own.
     */
    public float level(long now) {
        MediaSource s = source;
        if (s == null || !s.canMeter() || !state.playing() || now - peakAt > 500 || now - loudAt > 2500) {
            return -1f;
        }
        return smoothed;
    }

    /** Switches shuffle (only if the app reports it). */
    public void toggleShuffle() {
        MediaSource s = source;
        if (s != null && state.knowsShuffle()) {
            boolean on = !state.shuffle();
            state = state.withModes(on, state.repeat());
            hold();
            s.shuffle(on);
        }
    }

    /** Next repeat mode: off, whole list, this song, off (without the song step where the app cannot). */
    public void cycleRepeat() {
        MediaSource s = source;
        if (s != null && state.knowsRepeat()) {
            String next = PlaybackState.nextRepeat(state.repeat());
            if (next.equals(PlaybackState.REPEAT_TRACK) && !s.repeatsTrack()) {
                next = PlaybackState.REPEAT_OFF;
            }
            state = state.withModes(state.shuffle(), next);
            hold();
            s.repeat(next);
        }
    }

    public void togglePlayback() {
        MediaSource s = source;
        if (s != null && state.hasTrack()) {
            state = state.withPlaying(!state.playing(), clock());
            hold();
            s.command(MediaSource.Command.TOGGLE);
        }
    }

    public void next() {
        MediaSource s = source;
        if (s != null && state.connected()) {
            s.command(MediaSource.Command.NEXT);
        }
    }

    public void previous() {
        MediaSource s = source;
        if (s != null && state.connected()) {
            s.command(MediaSource.Command.PREVIOUS);
        }
    }

    /** Jumps to {@code fraction} (0..1) of the current track. */
    public void seek(float fraction) {
        MediaSource s = source;
        if (s == null || !state.hasPosition()) {
            return;
        }
        long target = (long) (Math.max(0f, Math.min(1f, fraction)) * state.length());
        long now = clock();
        state = new PlaybackState(true, state.title(), state.artist(), state.album(), state.playing(), target,
                state.length(), state.playing() ? now : 0, state.shuffle(), state.repeat());
        hold();
        s.seek(target);
    }

    /** Look for Spotify again right away. */
    public void retry() {
        MediaSource s = source;
        if (s != null) {
            s.retry();
        }
    }

    private void hold() {
        held = state;
        holdUntil = clock() + HOLD_MILLIS;
    }

    private long clock() {
        return clock > 0 ? clock : System.currentTimeMillis();
    }
}
