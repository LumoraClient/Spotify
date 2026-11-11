package dev.lumora.spotify.widget;

import dev.lumora.api.config.SettingsGroup;
import dev.lumora.spotify.Fakes;
import dev.lumora.spotify.SpotifyService;
import dev.lumora.spotify.media.PlaybackState;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WidgetTest {
    private final Fakes.Source source = new Fakes.Source();
    private final List<String> log = new ArrayList<>();
    private final SpotifyService service = new SpotifyService(() -> source, Runnable::run, Runnable::run, log::add);
    private final Fakes.Game game = new Fakes.Game();
    private final Fakes.Context context = new Fakes.Context(game);

    /** Registers the widget's settings the way Lumora does. */
    private static <W extends dev.lumora.api.hud.HudWidget> W configured(W widget) {
        SettingsGroup settings = new SettingsGroup("spotify.widget." + widget.id() + ".");
        widget.configure(settings);
        return widget;
    }

    @Test
    void thePlayerIsSmallInGameAndShowsControlsWithTheChat() {
        PlayerWidget w = configured(new PlayerWidget(service, game));
        service.start();
        assertFalse(w.isVisible(context), "hidden while Spotify plays nothing");
        source.play("A very long song title that does not fit into the widget", true, 30_000, 120_000, 10_000);
        assertTrue(w.isVisible(context));
        assertEquals(170, w.width(context));
        assertEquals(34, w.height(context));

        Fakes.Graphics small = new Fakes.Graphics();
        w.render(small, context);
        assertFalse(small.texts.contains("0:30"), "no times while minimized");
        assertTrue(small.texts.contains("Artist"));
        assertEquals(0, small.depth);
        assertEquals(0, small.scissors);

        game.screenOpen = true;
        Fakes.Graphics big = new Fakes.Graphics();
        w.render(big, context);
        assertTrue(big.texts.contains("0:30") && big.texts.contains("2:00"), big.texts.toString());
        assertEquals(0, big.depth);
        assertEquals(0, big.scissors);
    }

    @Test
    void theProgressBarCanUseTheLumoraAccentColour() {
        PlayerWidget w = configured(new PlayerWidget(service, game, () -> 0xFF3B82F6));
        service.start();
        source.play("Song", true, 30_000, 120_000, 10_000);
        Fakes.Graphics spotifyGreen = new Fakes.Graphics();
        w.render(spotifyGreen, context);
        assertTrue(spotifyGreen.fills.stream().anyMatch(f -> f[4] == PlayerWidget.SPOTIFY_GREEN), "Spotify green by default");
        w.lumoraAccent.set(true);
        assertFalse(w.progress.isVisible(), "the own colour is hidden while the accent is used");
        Fakes.Graphics accent = new Fakes.Graphics();
        w.render(accent, context);
        assertTrue(accent.fills.stream().anyMatch(f -> f[4] == 0xFF3B82F6), "the Lumora accent colour");
        assertFalse(accent.fills.stream().anyMatch(f -> f[4] == PlayerWidget.SPOTIFY_GREEN));
    }

    @Test
    void clicksWithTheChatOpenControlSpotify() {
        PlayerWidget w = configured(new PlayerWidget(service, game));
        service.start();
        service.tick(10_000);
        source.play("Song", true, 0, 100_000, 10_000);
        game.screenOpen = true;
        w.render(new Fakes.Graphics(), context);
        // cover on the right: controls at the left edge (x 2..40), icons at y 8..16
        PlayerWidget.Layout l = w.layout(true);
        int play = l.playX();
        int next = l.nextX();
        assertTrue(w.mouseClicked(play + 4, 12, 0));
        assertTrue(w.mouseClicked(next + 4, 12, 0));
        assertFalse(w.mouseClicked(play + 4, 12, 1), "right click does nothing");
        assertEquals(List.of("TOGGLE", "NEXT"), source.sent);
        // the bar: from after "0:00" to before "1:40"
        assertTrue(w.mouseClicked(80, 29, 0));
        assertTrue(source.sent.get(2).startsWith("SEEK "), source.sent.toString());

        game.screenOpen = false;
        assertFalse(w.mouseClicked(play + 4, 12, 0), "minimized: no controls");
        source.listener.state(PlaybackState.DISCONNECTED);
        assertTrue(w.mouseClicked(10, 10, 0));
        assertEquals(1, source.retries, "a click while disconnected looks for Spotify again");
    }

    @Test
    void theEditorShowsAnExampleAndTheCoverCanMove() {
        PlayerWidget w = configured(new PlayerWidget(service, game));
        context.editing = true;
        assertTrue(w.isVisible(context));
        Fakes.Graphics g = new Fakes.Graphics();
        w.render(g, context);
        assertTrue(g.texts.contains("Lumora Nights"), g.texts.toString());
        w.coverSide.set("left");
        PlayerWidget.Layout l = w.layout(true);
        assertEquals(0, l.coverX());
        assertTrue(l.controlsX() > l.textX(), "controls move to the side away from the cover");
        w.showCover.set(false);
        assertEquals(170 - 34, w.width(context));
    }

    @Test
    void theTextWidgetShowsTitleAndArtistWhilePlaying() {
        TrackWidget w = configured(new TrackWidget(service));
        service.start();
        source.play("Song", false, 0, 1_000, 0);
        assertFalse(w.isVisible(context), "paused: hidden, like the original");
        source.play("Song", true, 0, 1_000, 0);
        assertTrue(w.isVisible(context));
        Fakes.Graphics g = new Fakes.Graphics();
        w.render(g, context);
        assertEquals(List.of("title: ", "Song", "artist: ", "Artist"), g.texts);
        assertEquals(5 * 2 + "artist: Artist".length() * 6, w.width(context));
        assertNotNull(service.state());
    }
}
