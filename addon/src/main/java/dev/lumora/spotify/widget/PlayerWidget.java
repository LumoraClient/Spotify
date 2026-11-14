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
import dev.lumora.spotify.media.Artwork;
import dev.lumora.spotify.media.Cover;
import dev.lumora.spotify.media.PlaybackState;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;

/**
 * The Spotify player in eight layouts ({@link Style}): Modern (default), Dynamic Island, Glass, Visualizer, Minimal,
 * Vinyl, Micro and Classic (the look of 1.0). Every part can be switched on or off; the accent colour can follow the
 * album cover. Controls work by click while the chat is open.
 */
public final class PlayerWidget extends HudWidget {
    static final int HEIGHT = SpotifyService.COVER_SIZE;
    static final int COVER = SpotifyService.COVER_SIZE;
    static final int PAD = 4;
    static final int CONTROLS = 38;
    static final int ICON = 8;
    static final int ICON_GAP = 6;
    static final int BAR_Y = 28;
    static final int SPOTIFY_GREEN = 0xFF1ED760;
    static final int TIME_COLOR = 0xFFB3B3B3;
    static final int INACTIVE = 0x99FFFFFF;

    private final SpotifyService spotify;
    private final GameContext game;
    /** The player's Lumora accent colour (from the theme). */
    private final java.util.function.IntSupplier themeAccent;
    private final CoverPainter painter;

    ChoiceSetting style;
    IntegerSetting width;
    BooleanSetting showCover;
    ChoiceSetting coverSide;
    BooleanSetting showTitle;
    BooleanSetting showArtist;
    BooleanSetting showAlbum;
    BooleanSetting showTimes;
    BooleanSetting showPlay;
    BooleanSetting showSkip;
    BooleanSetting showShuffle;
    BooleanSetting showRepeat;
    BooleanSetting showLogo;
    BooleanSetting showProgress;
    BooleanSetting visualizer;
    BooleanSetting coverFlip;
    BooleanSetting vinylSpin;
    BooleanSetting glow;
    IntegerSetting glowStrength;
    BooleanSetting animations;
    ChoiceSetting accentMode;
    /** Own accent colour (accent mode "custom"); with rainbow. */
    ColorSetting progress;
    BooleanSetting accentBorder;
    BooleanSetting glass;
    ColorSetting background;
    IntegerSetting opacity;
    IntegerSetting corners;
    ColorSetting titleColor;
    ColorSetting artistColor;
    BooleanSetting minimize;
    BooleanSetting scroll;

    /** Clickable areas as last drawn (widget coordinates); the action gets the x of the click. */
    private final List<Hit> hits = new ArrayList<>();
    /** Ends of the classic progress bar as last drawn (for clicks). */
    private int barX0 = -1;
    private int barX1 = -1;
    private int accentNow = SPOTIFY_GREEN;
    private long accentAt;
    private static Artwork sampleArtwork;

    record Hit(int x0, int y0, int x1, int y1, DoubleConsumer action) {
        boolean contains(double x, double y) {
            return x >= x0 && x < x1 && y >= y0 && y < y1;
        }
    }

    public PlayerWidget(SpotifyService spotify, GameContext game) {
        this(spotify, game, () -> SPOTIFY_GREEN, CoverTextures.NONE);
    }

    public PlayerWidget(SpotifyService spotify, GameContext game, java.util.function.IntSupplier themeAccent) {
        this(spotify, game, themeAccent, CoverTextures.NONE);
    }

    public PlayerWidget(SpotifyService spotify, GameContext game, java.util.function.IntSupplier themeAccent,
                        CoverTextures textures) {
        super("player");
        this.spotify = spotify;
        this.game = game;
        this.themeAccent = themeAccent;
        this.painter = new CoverPainter(textures);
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
        BooleanSupplier notClassic = () -> style() != Style.CLASSIC;
        style = s.dropdown("style", Style.MODERN.id, Style.ids()).section(prefix + "section.layout");
        width = s.slider("width", 220, 90, 320).step(5);
        showCover = s.toggle("show_cover", true);
        coverSide = s.selection("cover_side", "right", "left", "right")
                .visibleWhen(() -> showCover.get() && style() == Style.CLASSIC);
        showLogo = s.checkbox("show_logo", true).visibleWhen(notClassic);

        showTitle = s.checkbox("show_title", true).section(prefix + "section.info").visibleWhen(notClassic);
        showArtist = s.checkbox("show_artist", true).visibleWhen(notClassic);
        showAlbum = s.checkbox("show_album", true).visibleWhen(() -> style().card());
        showTimes = s.checkbox("show_times", true).visibleWhen(() -> style().card());
        showProgress = s.checkbox("show_progress", true).visibleWhen(notClassic);

        showPlay = s.checkbox("show_play", true).section(prefix + "section.controls").visibleWhen(notClassic);
        showSkip = s.checkbox("show_skip", true).visibleWhen(() -> notClassic.getAsBoolean() && style() != Style.MICRO);
        showShuffle = s.checkbox("show_shuffle", false).visibleWhen(() -> style().card() || style() == Style.ISLAND);
        showRepeat = s.checkbox("show_repeat", false).visibleWhen(() -> style().card() || style() == Style.ISLAND);

        accentMode = s.selection("accent_mode", "cover", "cover", "spotify", "lumora", "custom")
                .section(prefix + "section.colors");
        progress = s.chroma("progress", SPOTIFY_GREEN, false).visibleWhen(() -> "custom".equals(accentMode.get()));
        accentBorder = s.toggle("accent_border", true).visibleWhen(notClassic);
        titleColor = s.color("title_color", 0xFFFFFFFF, false);
        artistColor = s.color("artist_color", 0xFFB3B3B3, false);

        glass = s.toggle("glass", false).section(prefix + "section.background")
                .visibleWhen(() -> style() != Style.CLASSIC && style() != Style.GLASS);
        background = s.color("background", 0xE6121212, true);
        opacity = s.slider("opacity", 100, 0, 100).step(5).unit(" %");
        corners = s.slider("corners", 6, 0, 12).unit(" px").visibleWhen(() -> style() != Style.ISLAND);

        visualizer = s.toggle("visualizer", false).section(prefix + "section.effects")
                .visibleWhen(() -> style() != Style.VISUALIZER && (style().card() || style() == Style.ISLAND));
        coverFlip = s.checkbox("cover_flip", true).visibleWhen(() -> notClassic.getAsBoolean() && showCover.get());
        vinylSpin = s.checkbox("vinyl_spin", true).visibleWhen(() -> style() == Style.VINYL);
        glow = s.toggle("glow", false).visibleWhen(notClassic);
        glowStrength = s.slider("glow_strength", 5, 1, 10).visibleWhen(() -> notClassic.getAsBoolean() && glow.get());
        animations = s.toggle("animations", true);

        minimize = s.toggle("minimize", true).section(prefix + "section.behavior");
        scroll = s.toggle("scroll", true);
    }

    Style style() {
        return style == null ? Style.MODERN : Style.of(style.get());
    }

    /** Big view: in the editor, while a screen (the chat) is open, or always if minimizing is off. */
    boolean maximized(RenderContext context) {
        return !minimize.get() || context.editing() || context.preview() || game.screenOpen();
    }

    @Override
    public boolean isVisible(RenderContext context) {
        return context.preview() || context.editing() || spotify.state().hasTrack();
    }

    /** Space around the content for the glow. */
    int glowMargin() {
        return style() != Style.CLASSIC && glow.get() ? 2 + glowStrength.get() / 2 : 0;
    }

    /** Width of the content of the new layouts. */
    int contentWidth() {
        Style s = style();
        return Math.max(s.minWidth, Math.min(s.maxWidth, width.get()));
    }

    int classicWidth() {
        return Math.max(Style.CLASSIC.minWidth, Math.min(Style.CLASSIC.maxWidth, width.get())) - (showCover.get() ? 0 : COVER);
    }

    @Override
    public int width(RenderContext context) {
        return style() == Style.CLASSIC ? classicWidth() : contentWidth() + 2 * glowMargin();
    }

    @Override
    public int height(RenderContext context) {
        return style() == Style.CLASSIC ? HEIGHT : style().height + 2 * glowMargin();
    }

    /** Example content for the editor without Spotify. */
    static PlaybackState sample(long now) {
        long length = 200_000;
        return new PlaybackState(true, "Lumora Nights", "Lumora", "Lumora", true, 0, length, now - now % length, false,
                PlaybackState.REPEAT_OFF);
    }

    /** Example cover for the editor: a violet to blue gradient with a soft light. */
    static synchronized Artwork sampleArtwork() {
        if (sampleArtwork == null) {
            int n = Artwork.SIZE;
            int[] px = new int[n * n];
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    float t = (x + y) / (2f * n);
                    int c = Draw.mix(0xFF7C3AED, 0xFF2563EB, t);
                    double d = Math.hypot(x - n * 0.32, y - n * 0.3) / n;
                    c = Draw.mix(c, 0xFFFFFFFF, (float) Math.max(0, 0.35 - d) * 1.4f);
                    px[y * n + x] = c | 0xFF000000;
                }
            }
            sampleArtwork = Artwork.of(px);
        }
        return sampleArtwork;
    }

    /** The accent colour now: from the cover, Spotify green, the Lumora accent or the own colour. */
    int accent(Artwork art, long now) {
        String mode = accentMode.get();
        int target = switch (mode) {
            case "spotify" -> SPOTIFY_GREEN;
            case "lumora" -> themeAccent.getAsInt();
            case "custom" -> progress.argbAt(now);
            default -> art != null ? art.accent() : SPOTIFY_GREEN;
        };
        if ("custom".equals(mode) || !animations.get() || accentAt == 0 || now < accentAt) {
            accentNow = target;
        } else {
            // the colour glides to the new cover's colour
            float k = (float) (1 - Math.exp(-(now - accentAt) / 220.0));
            accentNow = Draw.mix(accentNow, target, k) | 0xFF000000;
        }
        accentAt = now;
        return accentNow;
    }

    private int backgroundColor() {
        int c = background.argb();
        int a = Math.round((c >>> 24) * opacity.get() / 100f);
        return a << 24 | (c & 0xFFFFFF);
    }

    @Override
    public void render(HudGraphics g, RenderContext context) {
        long now = context.timeMillis();
        PlaybackState state = spotify.state();
        Artwork art = spotify.artwork();
        if (!state.hasTrack()) {
            state = sample(now);
            art = sampleArtwork();
        }
        int accent = accent(art, now);
        hits.clear();
        Style st = style();
        if (st == Style.CLASSIC) {
            renderClassic(g, context, state, spotify.state().hasTrack() ? spotify.cover() : null, accent, now);
            return;
        }
        painter.update(art, now);
        int m = glowMargin();
        int cw = contentWidth();
        int ch = st.height;
        int radius = st == Style.ISLAND ? ch / 2 : Math.min(corners.get(), ch / 2);
        if (m > 0) {
            float strength = glowStrength.get() / 10f;
            for (int k = 1; k <= m; k++) {
                float fall = 1f - (k - 1) / (float) m;
                Draw.ring(g, m - k, m - k, cw + 2 * k, ch + 2 * k, radius + k, Draw.fade(accent, 0.5f * strength * fall * fall));
            }
        }
        panel(g, m, m, cw, ch, radius, accent, st == Style.GLASS || glass.get());
        Frame f = new Frame(g, context, state, accent, now, m, m, cw, ch, maximized(context));
        switch (st) {
            case ISLAND -> island(f);
            case MINIMAL -> minimal(f);
            case MICRO -> micro(f);
            default -> card(f, st);
        }
    }

    /** Everything one render of the new layouts needs. */
    private record Frame(HudGraphics g, RenderContext context, PlaybackState state, int accent, long now, int ox, int oy,
                         int cw, int ch, boolean controls) {
    }

    private void panel(HudGraphics g, int x, int y, int w, int h, int r, int accent, boolean frosted) {
        int bg = backgroundColor();
        if (frosted) {
            bg = Draw.fade(bg, 0.6f);
        }
        if ((bg >>> 24) != 0) {
            g.roundedRect(x, y, w, h, r, bg);
        }
        if (frosted) {
            // frosted glass: a light veil, a brighter upper half, a white edge and a highlight along the top
            g.roundedRect(x, y, w, h, r, 0x16FFFFFF);
            g.fill(x + r, y + 1, x + w - r, y + h / 2, 0x0BFFFFFF);
            Draw.ring(g, x, y, w, h, r, 0x55FFFFFF);
            g.fill(x + Math.max(2, r), y + 1, x + w - Math.max(2, r), y + 2, 0x33FFFFFF);
        }
        if (accentBorder.get()) {
            Draw.ring(g, x, y, w, h, r, Draw.fade(accent, 0.8f));
        }
    }

    // --- layouts -------------------------------------------------------------------------------------------------

    private void card(Frame f, Style st) {
        HudGraphics g = f.g;
        int p = 4;
        int c = showCover.get() ? f.ch - 2 * p : 0;
        int coverX = f.ox + p;
        int coverY = f.oy + p;
        int x0 = showCover.get() ? coverX + c + 6 : f.ox + 7;
        if (st == Style.VINYL && showCover.get()) {
            int d = c - 2;
            int cx = coverX + c - d / 2 + 20;
            vinyl(g, cx, coverY + c / 2, d, f.now, vinylSpin.get() && animations.get() && f.state.playing(), f.accent);
            x0 += 20;
        }
        if (showCover.get()) {
            cover(f, coverX, coverY, c, Math.min(corners.get(), 6));
        }
        int x1 = f.ox + f.cw - 7;
        int right = group(f, x1, f.oy + 9, f.oy + 8);
        boolean viz = st == Style.VISUALIZER || visualizer.get();
        if (viz) {
            int vw = Math.min(44, (right - x0) * 2 / 5);
            if (vw >= 12) {
                int vx = right - vw;
                bars(f, vx, f.oy + 6, vw, 22);
                right = vx - 5;
            }
        }
        int tw = Math.max(10, right - x0);
        int y = f.oy + 6;
        y = text(f, f.state.title(), showTitle.get(), x0, y, tw, titleColor.argb());
        y = text(f, f.state.artist(), showArtist.get(), x0, y, tw, artistColor.argb());
        if (y <= f.oy + 26) {
            text(f, f.state.album(), showAlbum.get(), x0, y, tw, Draw.fade(artistColor.argb(), 0.7f));
        }
        progressRow(f, x0, x1, f.oy + f.ch - 7, 2, showTimes.get());
    }

    private void island(Frame f) {
        int p = 4;
        int c = showCover.get() ? f.ch - 2 * p : 0;
        int x0 = showCover.get() ? f.ox + p + c + 6 : f.ox + 12;
        if (showCover.get()) {
            cover(f, f.ox + p, f.oy + p, c, Math.min(c / 2, Math.max(3, corners.get())));
        }
        int x1 = f.ox + f.cw - 11;
        int right = group(f, x1, f.oy + 11, f.oy + 10);
        if (visualizer.get()) {
            int vw = Math.min(30, (right - x0) / 3);
            if (vw >= 9) {
                int vx = right - vw;
                bars(f, vx, f.oy + 8, vw, 14);
                right = vx - 4;
            }
        }
        int tw = Math.max(10, right - x0);
        int y = text(f, f.state.title(), showTitle.get(), x0, f.oy + 6, tw, titleColor.argb());
        text(f, f.state.artist(), showArtist.get(), x0, y, tw, artistColor.argb());
        progressRow(f, x0, right, f.oy + f.ch - 4, 1, false);
    }

    private void minimal(Frame f) {
        int p = 4;
        int c = showCover.get() ? f.ch - 2 * p : 0;
        int x0 = showCover.get() ? f.ox + p + c + 5 : f.ox + 5;
        if (showCover.get()) {
            cover(f, f.ox + p, f.oy + p, c, Math.min(corners.get(), 4));
        }
        int x1 = f.ox + f.cw - 5;
        int right = group(f, x1, f.oy + 8, f.oy + 7);
        int tw = Math.max(10, right - x0);
        if (showTitle.get()) {
            Draw.line(f.g, f.state.title(), x0, f.oy + 4, tw, titleColor.argb(), scroll.get(), false, f.now);
        }
        if (showArtist.get() && !f.state.artist().isEmpty()) {
            Draw.small(f.g, Draw.shorten(f.g, f.state.artist(), tw * 2), x0, f.oy + 14, artistColor.argb());
        }
        progressRow(f, x0, right, f.oy + f.ch - 3, 1, false);
    }

    private void micro(Frame f) {
        int p = 2;
        int c = showCover.get() ? f.ch - 2 * p : 0;
        int x0 = showCover.get() ? f.ox + p + c + 4 : f.ox + 5;
        if (showCover.get()) {
            cover(f, f.ox + p, f.oy + p, c, Math.min(corners.get(), 3));
        }
        int x1 = f.ox + f.cw - 4;
        int right = x1;
        if (showLogo.get()) {
            right -= 9;
            Draw.logo(f.g, right, f.oy + 3, 0xFF);
            right -= 4;
        }
        if (f.controls && showPlay.get()) {
            right -= ICON;
            playButton(f, right, f.oy + 4);
            right -= 4;
        }
        if (showTitle.get()) {
            Draw.line(f.g, f.state.title(), x0, f.oy + 4, Math.max(10, right - x0), titleColor.argb(), scroll.get(), false, f.now);
        }
        progressRow(f, x0, x1, f.oy + f.ch - 2, 1, false);
    }

    // --- parts ---------------------------------------------------------------------------------------------------

    /** One text line (if shown and not empty); returns the y of the next line. */
    private int text(Frame f, String value, boolean show, int x, int y, int width, int color) {
        if (!show || value.isEmpty()) {
            return y;
        }
        Draw.line(f.g, value, x, y, width, color, scroll.get(), false, f.now);
        return y + 10;
    }

    private void cover(Frame f, int x, int y, int size, int radius) {
        painter.draw(f.g, x, y, size, radius, coverFlip.get() && animations.get(), f.now,
                () -> Draw.emptyCover(f.g, x, y, size, f.accent));
    }

    /**
     * Controls and Spotify mark, right-aligned at {@code right}: shuffle, previous, play, next, repeat (the controls
     * only while the chat is open, if minimizing is on). Returns the x left of the group.
     */
    private int group(Frame f, int right, int iconY, int logoY) {
        int x = right;
        if (showLogo.get()) {
            x -= 9;
            Draw.logo(f.g, x, logoY, 0xFF);
            x -= ICON_GAP + 1;
        }
        if (!f.controls) {
            return x;
        }
        PlaybackState s = f.state;
        if (showRepeat.get() && s.knowsRepeat()) {
            x -= ICON;
            boolean on = !PlaybackState.REPEAT_OFF.equals(s.repeat());
            Draw.icon(f.g, Draw.REPEAT, x, iconY, 1, on ? f.accent : INACTIVE);
            if (PlaybackState.REPEAT_TRACK.equals(s.repeat())) {
                Draw.small(f.g, "1", x + 3, iconY + 2, f.accent);
            }
            hit(x, iconY, cx -> spotify.cycleRepeat());
            x -= ICON_GAP;
        }
        if (showSkip.get()) {
            x -= ICON;
            Draw.icon(f.g, Draw.NEXT, x, iconY, 1, 0xFFFFFFFF);
            hit(x, iconY, cx -> spotify.next());
            x -= ICON_GAP;
        }
        if (showPlay.get()) {
            x -= ICON;
            playButton(f, x, iconY);
            x -= ICON_GAP;
        }
        if (showSkip.get()) {
            x -= ICON;
            Draw.icon(f.g, Draw.PREVIOUS, x, iconY, 1, 0xFFFFFFFF);
            hit(x, iconY, cx -> spotify.previous());
            x -= ICON_GAP;
        }
        if (showShuffle.get() && s.knowsShuffle()) {
            x -= ICON;
            Draw.icon(f.g, Draw.SHUFFLE, x, iconY, 1, s.shuffle() ? f.accent : INACTIVE);
            hit(x, iconY, cx -> spotify.toggleShuffle());
            x -= ICON_GAP;
        }
        return x;
    }

    private void playButton(Frame f, int x, int y) {
        Draw.icon(f.g, f.state.playing() ? Draw.PAUSE : Draw.PLAY, x, y, 1, 0xFFFFFFFF);
        hit(x, y, cx -> spotify.togglePlayback());
    }

    private void hit(int iconX, int iconY, DoubleConsumer action) {
        hits.add(new Hit(iconX - 2, iconY - 3, iconX + ICON + 2, iconY + ICON + 3, action));
    }

    /** Progress bar (and with {@code times} "1:42 / 3:20" at its right end) from x0 to x1. */
    private void progressRow(Frame f, int x0, int x1, int y, int height, boolean times) {
        if (!f.state.hasPosition() || !showProgress.get() && !times) {
            return;
        }
        int end = x1;
        if (times) {
            String t = PlaybackState.time(f.state.position(f.now)) + " / " + PlaybackState.time(f.state.length());
            int tw = Draw.smallWidth(f.g, t);
            Draw.small(f.g, t, x1 - tw, y - 1, TIME_COLOR);
            end = x1 - tw - 4;
        }
        if (showProgress.get() && end - x0 > 4) {
            bar(f.g, x0, y, end, height, f.state.progress(f.now), f.accent);
            int bx0 = x0;
            int bx1 = end;
            if (f.controls) {
                hits.add(new Hit(bx0 - 3, y - 3, bx1 + 3, y + height + 3,
                        cx -> spotify.seek((float) ((cx - bx0) / Math.max(1, bx1 - bx0)))));
            }
        }
    }

    private void bars(Frame f, int x, int y, int w, int h) {
        spotify.wantLevel(f.now);
        float[] heights = Visualizer.heights(Visualizer.count(w), spotify.level(f.now), f.state.playing(),
                animations.get(), f.now);
        Visualizer.draw(f.g, x, y, w, h, heights, f.accent);
    }

    /** A record next to the cover: grooves, a label in the accent colour and a light that turns while it spins. */
    static void vinyl(HudGraphics g, int cx, int cy, int d, long now, boolean spin, int accent) {
        int x = cx - d / 2;
        int y = cy - d / 2;
        Draw.circle(g, x, y, d, 0xFF0C0C0C);
        boolean light = true;
        for (int k = 2; d - 2 * k > d * 0.42; k += 2) {
            Draw.circle(g, x + k, y + k, d - 2 * k, light ? 0xFF181818 : 0xFF101010);
            light = !light;
        }
        int label = Math.max(4, Math.round(d * 0.38f));
        Draw.circle(g, cx - label / 2, cy - label / 2, label, accent);
        Draw.circle(g, cx - 1, cy - 1, 2, 0xFF050505);
        double angle = spin ? now * 0.0035 : 0.8;
        for (int side = 0; side < 2; side++) {
            double a = angle + side * Math.PI;
            for (double r = d * 0.26; r < d * 0.47; r += 1) {
                int px = (int) Math.round(cx + r * Math.cos(a));
                int py = (int) Math.round(cy + r * Math.sin(a));
                g.fill(px, py, px + 1, py + 1, 0x40FFFFFF);
            }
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

    // --- classic (LumoraSpotify 1.0) -----------------------------------------------------------------------------

    /** Where everything of the classic layout sits; the same numbers are used for drawing and for clicks. */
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
        int w = classicWidth();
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

    private void renderClassic(HudGraphics g, RenderContext context, PlaybackState state, Cover cover, int accent, long now) {
        boolean maximized = maximized(context);
        Layout l = layout(maximized);
        int bg = backgroundColor();
        if ((bg >>> 24) != 0) {
            if (corners.get() > 0) {
                g.roundedRect(0, 0, l.width(), HEIGHT, Math.min(corners.get(), 6), bg);
            } else {
                g.fill(0, 0, l.width(), HEIGHT, bg);
            }
        }
        if (l.cover()) {
            if (cover != null) {
                Draw.cover(g, cover, l.coverX(), 0);
            } else if (!spotify.state().hasTrack()) {
                Draw.cover(g, sampleArtwork().grid(COVER), l.coverX(), 0);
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
                Draw.small(g, current, x0, BAR_Y - 1, TIME_COLOR);
                Draw.small(g, total, x1 - tw, BAR_Y - 1, TIME_COLOR);
                barX0 = x0 + cw + 3;
                barX1 = x1 - tw - 3;
                bar(g, barX0, BAR_Y, barX1, 2, state.progress(now), accent);
            }
        } else if (state.hasPosition()) {
            bar(g, l.contentX(), HEIGHT - 1, l.contentRight(), 1, state.progress(now), accent);
        }
    }

    // --- clicks --------------------------------------------------------------------------------------------------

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
        boolean open = !minimize.get() || game.screenOpen();
        if (!open) {
            return false;
        }
        if (style() == Style.CLASSIC) {
            return classicClick(x, y, state);
        }
        for (Hit h : List.copyOf(hits)) {
            if (h.contains(x, y)) {
                h.action().accept(x);
                return true;
            }
        }
        return false;
    }

    private boolean classicClick(double x, double y, PlaybackState state) {
        Layout l = layout(true);
        if (y >= l.iconY() - 3 && y < l.iconY() + ICON + 3) {
            if (classicHit(x, l.previousX())) {
                spotify.previous();
                return true;
            }
            if (classicHit(x, l.playX())) {
                spotify.togglePlayback();
                return true;
            }
            if (classicHit(x, l.nextX())) {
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

    private static boolean classicHit(double x, int iconX) {
        return x >= iconX - 2 && x < iconX + ICON + 2;
    }

    /** Whether the cover is drawn sharp (as a texture) or as cells. */
    boolean sharpCover() {
        return painter.sharp();
    }

    /** Clickable areas of the last render (tests). */
    List<Hit> hits() {
        return List.copyOf(hits);
    }
}
