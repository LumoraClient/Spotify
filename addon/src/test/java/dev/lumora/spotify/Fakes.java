package dev.lumora.spotify;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.lumora.api.game.ConnectionInfo;
import dev.lumora.api.game.GameContext;
import dev.lumora.api.game.PlayerSnapshot;
import dev.lumora.api.hud.RenderContext;
import dev.lumora.api.i18n.Translations;
import dev.lumora.api.render.HudGraphics;
import dev.lumora.api.render.TextureRef;
import dev.lumora.spotify.media.MediaSource;
import dev.lumora.spotify.media.PlaybackState;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Test doubles for the Lumora API and the media source. */
public final class Fakes {
    private Fakes() {
    }

    /** The texts of a language file of the addon. */
    public static Map<String, String> lang(String file) throws IOException {
        try (InputStream in = Fakes.class.getResourceAsStream("/assets/spotify/lang/" + file)) {
            return new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8),
                    new TypeToken<Map<String, String>>() { }.getType());
        }
    }

    /** Records texts and fills; checks that push/pop and scissors are balanced. */
    public static final class Graphics implements HudGraphics {
        public final List<String> texts = new ArrayList<>();
        public final List<int[]> fills = new ArrayList<>();
        public final List<TextureRef> textures = new ArrayList<>();
        public int depth;
        public int scissors;

        @Override
        public int textWidth(String text) {
            return text.length() * 6;
        }

        @Override
        public int lineHeight() {
            return 9;
        }

        @Override
        public void text(String text, int x, int y, int color, boolean shadow) {
            texts.add(text);
        }

        @Override
        public void fill(int x1, int y1, int x2, int y2, int color) {
            fills.add(new int[]{x1, y1, x2, y2, color});
        }

        @Override
        public void texture(TextureRef texture, int x, int y, int width, int height, float u, float v,
                            int regionWidth, int regionHeight, int textureWidth, int textureHeight) {
            textures.add(texture);
        }

        @Override
        public void push() {
            depth++;
        }

        @Override
        public void pop() {
            depth--;
        }

        @Override
        public void translate(float x, float y) {
        }

        @Override
        public void scale(float x, float y) {
        }

        @Override
        public void enableScissor(int x1, int y1, int x2, int y2) {
            scissors++;
        }

        @Override
        public void disableScissor() {
            scissors--;
        }

        @Override
        public <T> Optional<T> unwrap(Class<T> type) {
            return Optional.empty();
        }
    }

    public static final class Game implements GameContext {
        public boolean screenOpen;

        @Override public boolean inWorld() { return true; }
        @Override public Optional<PlayerSnapshot> player() { return Optional.empty(); }
        @Override public Optional<String> dimension() { return Optional.empty(); }
        @Override public Optional<String> gameMode() { return Optional.empty(); }
        @Override public ConnectionInfo connection() { return ConnectionInfo.NONE; }
        @Override public boolean screenOpen() { return screenOpen; }
        @Override public Optional<String> screen() { return screenOpen ? Optional.of("ChatScreen") : Optional.empty(); }
        @Override public boolean hudHidden() { return false; }
        @Override public boolean windowFocused() { return true; }
        @Override public int fps() { return 60; }
        @Override public long clientTicks() { return 0; }
    }

    public static final class Context implements RenderContext {
        public boolean preview;
        public boolean editing;
        public long time = 10_000;
        private final Game game;

        public Context(Game game) {
            this.game = game;
        }

        @Override public boolean preview() { return preview; }
        @Override public boolean editing() { return editing; }
        @Override public float partialTick() { return 0; }
        @Override public int screenWidth() { return 480; }
        @Override public int screenHeight() { return 270; }
        @Override public int guiScale() { return 2; }
        @Override public long timeMillis() { return time; }
        @Override public GameContext game() { return game; }
        @Override public Translations translations() { return TRANSLATIONS; }
    }

    public static final Translations TRANSLATIONS = new Translations() {
        @Override public String translate(String key, Object... args) { return key.substring(key.lastIndexOf('.') + 1); }
        @Override public boolean has(String key) { return true; }
        @Override public String language() { return "en_us"; }
    };

    /** Media source driven by the test. */
    public static final class Source implements MediaSource {
        public final List<String> sent = new ArrayList<>();
        public Listener listener;
        public boolean closed;
        public int retries;
        public boolean meterOn;
        public boolean canMeter;
        public boolean repeatsTrack = true;

        @Override public void start(Listener listener) { this.listener = listener; }
        @Override public void poll(long now) { }
        @Override public void command(Command command) { sent.add(command.name()); }
        @Override public void seek(long millis) { sent.add("SEEK " + millis); }
        @Override public void retry() { retries++; }
        @Override public void shuffle(boolean on) { sent.add("SHUFFLE " + on); }
        @Override public void repeat(String mode) { sent.add("REPEAT " + mode); }
        @Override public void meter(boolean on) { meterOn = on; }
        @Override public boolean canMeter() { return canMeter; }
        @Override public boolean repeatsTrack() { return repeatsTrack; }
        @Override public void close() { closed = true; }

        public void play(String title, boolean playing, long position, long length, long at) {
            listener.state(new PlaybackState(true, title, "Artist", "Album", playing, position, length, playing ? at : 0));
        }

        /** A state with shuffle and repeat reported. */
        public void playWithModes(String title, boolean playing, Boolean shuffle, String repeat) {
            listener.state(new PlaybackState(true, title, "Artist", "Album", playing, 30_000, 120_000, playing ? 10_000 : 0,
                    shuffle, repeat));
        }
    }
}
