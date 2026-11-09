package dev.lumora.spotify.widget;

import dev.lumora.api.config.BooleanSetting;
import dev.lumora.api.config.ColorSetting;
import dev.lumora.api.config.SettingsGroup;
import dev.lumora.api.hud.HudWidget;
import dev.lumora.api.hud.RenderContext;
import dev.lumora.api.hud.WidgetCategory;
import dev.lumora.api.hud.WidgetPlacement;
import dev.lumora.api.render.Colors;
import dev.lumora.api.render.HudGraphics;
import dev.lumora.spotify.SpotifyService;
import dev.lumora.spotify.media.PlaybackState;

/** Plain text widget: "Title: ..." and "Artist: ..." while Spotify plays. */
public final class TrackWidget extends HudWidget {
    static final int PAD = 5;
    static final int LINE = 11;

    private final SpotifyService spotify;
    BooleanSetting labels;
    BooleanSetting background;
    ColorSetting labelColor;
    ColorSetting valueColor;
    private int lastWidth = 120;

    public TrackWidget(SpotifyService spotify) {
        super("track");
        this.spotify = spotify;
    }

    @Override
    public String category() {
        return WidgetCategory.GENERAL;
    }

    @Override
    public WidgetPlacement defaultPlacement() {
        return WidgetPlacement.at(0.01f, 0.3f);
    }

    @Override
    public void configure(SettingsGroup s) {
        String prefix = s.translationPrefix();
        labels = s.toggle("labels", true).section(prefix + "section.look");
        background = s.checkbox("background", true);
        labelColor = s.color("label_color", Colors.MUTED, false).section(prefix + "section.colors");
        valueColor = s.chroma("value_color", Colors.TEXT, false);
    }

    @Override
    public boolean isVisible(RenderContext context) {
        PlaybackState s = spotify.state();
        return context.preview() || context.editing() || s.hasTrack() && s.playing();
    }

    @Override
    public int width(RenderContext context) {
        return lastWidth;
    }

    @Override
    public int height(RenderContext context) {
        return PAD * 2 + LINE * 2 - 2;
    }

    @Override
    public void render(HudGraphics g, RenderContext context) {
        PlaybackState s = spotify.state();
        String title = s.hasTrack() ? s.title() : "Lumora Nights";
        String artist = s.hasTrack() ? s.artist() : "Lumora";
        String titleLabel = labels.get() ? context.translations().translate(addonId() + ".track.title") + ": " : "";
        String artistLabel = labels.get() ? context.translations().translate(addonId() + ".track.artist") + ": " : "";
        int w1 = g.textWidth(titleLabel) + g.textWidth(title);
        int w2 = g.textWidth(artistLabel) + g.textWidth(artist);
        lastWidth = PAD * 2 + Math.max(w1, w2);
        if (background.get()) {
            g.card(0, 0, lastWidth, height(context), 4, Colors.withAlpha(Colors.BACKGROUND, 0xB0),
                    Colors.withAlpha(Colors.BORDER, 0xC0));
        }
        int value = valueColor.argbAt(context.timeMillis());
        row(g, titleLabel, title, PAD, labelColor.argb(), value);
        row(g, artistLabel, artist, PAD + LINE, labelColor.argb(), value);
    }

    private static void row(HudGraphics g, String label, String value, int y, int labelColor, int valueColor) {
        int x = PAD;
        if (!label.isEmpty()) {
            g.text(label, x, y, labelColor, false);
            x += g.textWidth(label);
        }
        g.text(value, x, y, valueColor, false);
    }
}
