package dev.lumora.spotify.widget;

import dev.lumora.api.config.BooleanSetting;
import dev.lumora.api.config.ChoiceSetting;
import dev.lumora.api.config.ColorSetting;
import dev.lumora.api.config.IntegerSetting;
import dev.lumora.api.config.SettingsGroup;
import dev.lumora.api.game.GameContext;
import dev.lumora.api.hud.HudWidget;
import dev.lumora.api.hud.RenderContext;
import dev.lumora.api.hud.WidgetCategory;
import dev.lumora.api.hud.WidgetPlacement;
import dev.lumora.api.render.HudGraphics;
import dev.lumora.spotify.SpotifyService;
import dev.lumora.spotify.media.Cover;
import dev.lumora.spotify.media.PlaybackState;

/**
 * The Spotify player: cover, title and artist, and while the chat is open (or always, if set) the controls and the
 * progress bar with the times. A click on a control or on the bar works while the chat is open.
 */
public final class PlayerWidget extends HudWidget {
    static final int HEIGHT = SpotifyService.COVER_SIZE;
    static final int COVER = SpotifyService.COVER_SIZE;
    static final int PAD = 4;
    static final int CONTROLS = 38;
    static final int ICON = 8;
    static final int BAR_Y = 28;
    static final int SPOTIFY_GREEN = 0xFF1ED760;

    private final SpotifyService spotify;
    private final GameContext game;
    BooleanSetting showCover;
    ChoiceSetting coverSide;
    IntegerSetting width;
    BooleanSetting rounded;
    ColorSetting background;
    BooleanSetting minimize;
    BooleanSetting scroll;
    /** Progress bar in the player's Lumora accent colour instead of its own colour (Lumora API 1.5). */
    BooleanSetting lumoraAccent;
    ColorSetting progress;
    ColorSetting titleColor;
    ColorSetting artistColor;
    /** Ends of the progress bar as last drawn (for clicks). */
    private int barX0 = -1;
    private int barX1 = -1;

    /** The player's Lumora accent colour (from the theme). */
    private final java.util.function.IntSupplier themeAccent;

    public PlayerWidget(SpotifyService spotify, GameContext game) {
        this(spotify, game, () -> SPOTIFY_GREEN);
    }

    public PlayerWidget(SpotifyService spotify, GameContext game, java.util.function.IntSupplier themeAccent) {
        super("player");
        this.spotify = spotify;
        this.game = game;
        this.themeAccent = themeAccent;
    }

    @Override
    public String category() {
        return WidgetCategory.GENERAL;
    }

    @Override
    public WidgetPlacement defaultPlacement() {
        // top right, like the original Spotify addon
        return WidgetPlacement.at(0.99f, 0.01f).enabledByDefault();
    }

    @Override
    public void configure(SettingsGroup s) {
        String prefix = s.translationPrefix();
        showCover = s.toggle("show_cover", true).section(prefix + "section.look");
        coverSide = s.selection("cover_side", "right", "left", "right").requires(showCover);
        width = s.slider("width", 170, 140, 320).step(5);
        rounded = s.checkbox("rounded", true);
        background = s.color("background", 0xE6121212, true);
        minimize = s.toggle("minimize", true).section(prefix + "section.behavior");
        scroll = s.toggle("scroll", true);
        lumoraAccent = s.toggle("lumora_accent", false).section(prefix + "section.colors");
        progress = s.chroma("progress", SPOTIFY_GREEN, false).visibleWhen(() -> !lumoraAccent.get());
        titleColor = s.color("title_color", 0xFFFFFFFF, false);
        artistColor = s.color("artist_color", 0xFFB3B3B3, false);
    }

    /** Where everything sits; the same numbers are used for drawing and for clicks. */
    record Layout(int width, boolean cover, int coverX, int contentX, int contentRight, boolean maximized,
                  int textX, int textRight, int controlsX) {
        int playX() {
            return controlsX + (CONTROLS - ICON) / 2;
        }

        int previousX() {
            return controlsX + 1;
        }

        int nextX() {
            return controlsX + CONTROLS - ICON - 1;
        }

        int iconY() {
            return 8;
        }
    }

    Layout layout(boolean maximized) {
        boolean cover = showCover.get();
        boolean coverRight = cover && "right".equals(coverSide.get());
        int w = width.get() - (cover ? 0 : COVER);
        int coverX = coverRight ? w - COVER : 0;
        int contentX = cover && !coverRight ? COVER : 0;
        int contentRight = coverRight ? w - COVER : w;
        int textX = contentX + PAD;
        int textRight = contentRight - PAD;
        int controlsX = -1;
        if (maximized) {
            // the controls sit on the side away from the cover
            if (coverRight) {
                controlsX = contentX + 2;
                textX = controlsX + CONTROLS + 2;
            } else {
                controlsX = contentRight - 2 - CONTROLS;
                textRight = controlsX - 2;
            }
        }
        return new Layout(w, cover, coverX, contentX, contentRight, maximized, textX, textRight, controlsX);
    }

    /** Big view: in the editor, while a screen (the chat) is open, or always if minimizing is off. */
    boolean maximized(RenderContext context) {
        return !minimize.get() || context.editing() || context.preview() || game.screenOpen();
    }

    @Override
    public boolean isVisible(RenderContext context) {
        return context.preview() || context.editing() || spotify.state().hasTrack();
    }

    @Override
    public int width(RenderContext context) {
        return width.get() - (showCover.get() ? 0 : COVER);
    }

    @Override
    public int height(RenderContext context) {
        return HEIGHT;
    }

    @Override
    public void render(HudGraphics g, RenderContext context) {
        long now = context.timeMillis();
        PlaybackState state = spotify.state();
        Cover cover = spotify.cover();
        if (!state.hasTrack()) {
            state = sample(now);
            cover = null;
        }
        boolean maximized = maximized(context);
        Layout l = layout(maximized);

        int bg = background.argb();
        if ((bg >>> 24) != 0) {
            if (rounded.get()) {
                g.roundedRect(0, 0, l.width(), HEIGHT, 4, bg);
            } else {
                g.fill(0, 0, l.width(), HEIGHT, bg);
            }
        }
        int accent = lumoraAccent.get() ? themeAccent.getAsInt() : progress.argbAt(now);
        if (l.cover()) {
            if (cover != null) {
                Draw.cover(g, cover, l.coverX(), 0);
            } else {
                Draw.emptyCover(g, l.coverX(), 0, COVER, accent);
            }
        }

        // with the cover on the right the text leans against it
        boolean right = l.cover() && l.coverX() > 0;
        int textWidth = Math.max(10, l.textRight() - l.textX());
        int titleY = maximized ? 4 : 7;
        Draw.line(g, state.title(), l.textX(), titleY, textWidth, titleColor.argb(), scroll.get(), right, now);
        Draw.line(g, state.artist(), l.textX(), titleY + 10, textWidth, artistColor.argb(), scroll.get(), right, now);

        if (maximized) {
            int c = 0xFFFFFFFF;
            Draw.icon(g, Draw.PREVIOUS, l.previousX(), l.iconY(), 1, c);
            Draw.icon(g, state.playing() ? Draw.PAUSE : Draw.PLAY, l.playX(), l.iconY(), 1, c);
            Draw.icon(g, Draw.NEXT, l.nextX(), l.iconY(), 1, c);
            if (state.hasPosition()) {
                String current = PlaybackState.time(state.position(now));
                String total = PlaybackState.time(state.length());
                int x0 = l.contentX() + PAD;
                int x1 = l.contentRight() - PAD;
                int cw = Draw.smallWidth(g, current);
                int tw = Draw.smallWidth(g, total);
                Draw.small(g, current, x0, BAR_Y - 1, 0xFFB3B3B3);
                Draw.small(g, total, x1 - tw, BAR_Y - 1, 0xFFB3B3B3);
                barX0 = x0 + cw + 3;
                barX1 = x1 - tw - 3;
                bar(g, barX0, BAR_Y, barX1, 2, state.progress(now), accent);
            }
        } else if (state.hasPosition()) {
            bar(g, l.contentX(), HEIGHT - 1, l.contentRight(), 1, state.progress(now), accent);
        }
    }

    private static void bar(HudGraphics g, int x0, int y, int x1, int h, float progress, int color) {
        if (x1 <= x0) {
            return;
        }
        int split = x0 + Math.round((x1 - x0) * Math.max(0f, Math.min(1f, progress)));
        g.fill(split, y, x1, y + h, 0xFF444444);
        g.fill(x0, y, split, y + h, color);
    }

    /** Example content for the editor without Spotify. */
    static PlaybackState sample(long now) {
        long length = 200_000;
        return new PlaybackState(true, "Lumora Nights", "Lumora", "Lumora", true, 0, length, now - now % length);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button != 0) {
            return false;
        }
        PlaybackState state = spotify.state();
        if (!state.connected()) {
            spotify.retry();
            return true;
        }
        Layout l = layout(!minimize.get() || game.screenOpen());
        if (!l.maximized()) {
            return false;
        }
        if (y >= l.iconY() - 3 && y < l.iconY() + ICON + 3) {
            if (hit(x, l.previousX())) {
                spotify.previous();
                return true;
            }
            if (hit(x, l.playX())) {
                spotify.togglePlayback();
                return true;
            }
            if (hit(x, l.nextX())) {
                spotify.next();
                return true;
            }
        }
        if (state.hasPosition() && y >= BAR_Y - 3 && y < HEIGHT) {
            int x0 = barX0;
            int x1 = barX1;
            if (x >= x0 - 4 && x <= x1 + 4 && x1 > x0) {
                spotify.seek((float) ((x - x0) / (x1 - x0)));
                return true;
            }
        }
        return false;
    }

    private static boolean hit(double x, int iconX) {
        return x >= iconX - 2 && x < iconX + ICON + 2;
    }
}
