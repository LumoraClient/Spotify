package dev.lumora.spotify.widget;

import dev.lumora.api.config.SettingsGroup;
import dev.lumora.api.render.TextureRef;
import dev.lumora.spotify.Fakes;
import dev.lumora.spotify.SpotifyService;
import dev.lumora.spotify.media.PlaybackState;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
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

    private PlayerWidget classic() {
        PlayerWidget w = configured(new PlayerWidget(service, game));
        w.style.select("classic");
        w.width.set(170);
        return w;
    }

    static byte[] png(int rgb) throws Exception {
        BufferedImage image = new BufferedImage(40, 40, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 40; y++) {
            for (int x = 0; x < 40; x++) {
                image.setRGB(x, y, rgb);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    // --- classic, the look of 1.0 ------------------------------------------------------------------------------

    @Test
    void theClassicPlayerIsSmallInGameAndShowsControlsWithTheChat() {
        PlayerWidget w = classic();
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
    void theAccentColourCanBeSpotifyGreenTheLumoraAccentOrOwn() {
        PlayerWidget w = configured(new PlayerWidget(service, game, () -> 0xFF3B82F6));
        w.style.select("classic");
        w.animations.set(false);
        service.start();
        source.play("Song", true, 30_000, 120_000, 10_000);
        w.accentMode.select("spotify");
        Fakes.Graphics green = new Fakes.Graphics();
        w.render(green, context);
        assertTrue(green.fills.stream().anyMatch(f -> f[4] == PlayerWidget.SPOTIFY_GREEN), "Spotify green");
        assertFalse(w.progress.isVisible(), "the own colour only for the custom mode");
        w.accentMode.select("lumora");
        Fakes.Graphics accent = new Fakes.Graphics();
        w.render(accent, context);
        assertTrue(accent.fills.stream().anyMatch(f -> f[4] == 0xFF3B82F6), "the Lumora accent colour");
        w.accentMode.select("custom");
        assertTrue(w.progress.isVisible());
        w.progress.set(0xFFFF00FF);
        Fakes.Graphics own = new Fakes.Graphics();
        w.render(own, context);
        assertTrue(own.fills.stream().anyMatch(f -> f[4] == 0xFFFF00FF), "own colour");
    }

    @Test
    void classicClicksWithTheChatOpenControlSpotify() {
        PlayerWidget w = classic();
        service.start();
        service.tick(10_000);
        source.play("Song", true, 0, 100_000, 10_000);
        game.screenOpen = true;
        w.render(new Fakes.Graphics(), context);
        PlayerWidget.Layout l = w.layout(true);
        assertTrue(w.mouseClicked(l.playX() + 4, 12, 0));
        assertTrue(w.mouseClicked(l.nextX() + 4, 12, 0));
        assertFalse(w.mouseClicked(l.playX() + 4, 12, 1), "right click does nothing");
        assertEquals(List.of("TOGGLE", "NEXT"), source.sent);
        assertTrue(w.mouseClicked(80, 29, 0));
        assertTrue(source.sent.get(2).startsWith("SEEK "), source.sent.toString());

        game.screenOpen = false;
        assertFalse(w.mouseClicked(l.playX() + 4, 12, 0), "minimized: no controls");
        source.listener.state(PlaybackState.DISCONNECTED);
        assertTrue(w.mouseClicked(10, 10, 0));
        assertEquals(1, source.retries, "a click while disconnected looks for Spotify again");
    }

    @Test
    void theClassicCoverCanMove() {
        PlayerWidget w = classic();
        context.editing = true;
        assertTrue(w.isVisible(context));
        Fakes.Graphics g = new Fakes.Graphics();
        w.render(g, context);
        assertTrue(g.texts.contains("Lumora Nights"), g.texts.toString());
        w.coverSide.select("left");
        PlayerWidget.Layout l = w.layout(true);
        assertEquals(0, l.coverX());
        assertTrue(l.controlsX() > l.textX(), "controls move to the side away from the cover");
        w.showCover.set(false);
        assertEquals(170 - 34, w.width(context));
    }

    // --- the new layouts --------------------------------------------------------------------------------------

    @Test
    void everyLayoutDrawsCleanlyInGameAndWithTheChat() {
        PlayerWidget w = configured(new PlayerWidget(service, game));
        service.start();
        source.playWithModes("A very long song title that does not fit into any of the layouts", true, false,
                PlaybackState.REPEAT_LIST);
        w.showShuffle.set(true);
        w.showRepeat.set(true);
        w.visualizer.set(true);
        w.glow.set(true);
        for (String style : Style.ids()) {
            w.style.select(style);
            for (boolean chat : new boolean[]{false, true}) {
                game.screenOpen = chat;
                Fakes.Graphics g = new Fakes.Graphics();
                w.render(g, context);
                assertEquals(0, g.depth, style + ": push and pop balanced");
                assertEquals(0, g.scissors, style + ": scissors balanced");
                assertTrue(w.width(context) > 0 && w.height(context) > 0);
                for (int[] f : g.fills) {
                    assertTrue(f[0] >= -1 && f[1] >= -1 && f[2] <= w.width(context) + 1 && f[3] <= w.height(context) + 1,
                            style + ": everything inside the widget " + java.util.Arrays.toString(f));
                }
            }
        }
    }

    @Test
    void modernShowsTitleArtistAlbumTimesAndTheGlowMakesRoom() {
        PlayerWidget w = configured(new PlayerWidget(service, game));
        service.start();
        source.play("Song", true, 30_000, 120_000, 10_000);
        assertEquals("modern", w.style.get(), "the new default layout");
        assertEquals(220, w.width(context));
        assertEquals(44, w.height(context));
        Fakes.Graphics g = new Fakes.Graphics();
        w.render(g, context);
        assertTrue(g.texts.containsAll(List.of("Song", "Artist", "Album", "0:30 / 2:00")), g.texts.toString());
        w.showAlbum.set(false);
        w.showTimes.set(false);
        Fakes.Graphics fewer = new Fakes.Graphics();
        w.render(fewer, context);
        assertFalse(fewer.texts.contains("Album") || fewer.texts.contains("0:30 / 2:00"), fewer.texts.toString());
        w.glow.set(true);
        assertEquals(220 + 2 * w.glowMargin(), w.width(context));
        assertTrue(w.glowMargin() > 0);
        w.style.select("micro");
        w.glow.set(false);
        assertEquals(170, w.width(context), "Micro stays small");
        assertEquals(16, w.height(context));
    }

    @Test
    void shuffleAndRepeatAppearWhenSpotifyReportsThemAndClicksSwitchThem() {
        PlayerWidget w = configured(new PlayerWidget(service, game));
        service.start();
        service.tick(10_000);
        w.showShuffle.set(true);
        w.showRepeat.set(true);
        w.showLogo.set(false);
        game.screenOpen = true;
        source.play("Song", true, 0, 100_000, 10_000);
        w.render(new Fakes.Graphics(), context);
        int withoutModes = w.hits().size();
        source.playWithModes("Song", true, false, PlaybackState.REPEAT_OFF);
        w.render(new Fakes.Graphics(), context);
        List<PlayerWidget.Hit> hits = w.hits();
        assertEquals(withoutModes + 2, hits.size(), "shuffle and repeat only once Spotify reports them");
        // the group from the right: repeat, next, play, previous, shuffle; the progress bar comes last
        PlayerWidget.Hit repeat = hits.get(0);
        PlayerWidget.Hit shuffle = hits.get(4);
        assertTrue(w.mouseClicked(repeat.x0() + 3, repeat.y0() + 4, 0));
        assertTrue(w.mouseClicked(shuffle.x0() + 3, shuffle.y0() + 4, 0));
        assertEquals(List.of("REPEAT list", "SHUFFLE true"), source.sent);
        assertEquals(PlaybackState.REPEAT_LIST, service.state().repeat(), "shown at once");
        assertTrue(service.state().shuffle());
        PlayerWidget.Hit play = hits.get(2);
        assertTrue(w.mouseClicked(play.x0() + 3, play.y0() + 4, 0));
        assertEquals("TOGGLE", source.sent.get(2));
        PlayerWidget.Hit bar = hits.get(hits.size() - 1);
        assertTrue(w.mouseClicked(bar.x0() + 20, bar.y0() + 3, 0));
        assertTrue(source.sent.get(3).startsWith("SEEK "), source.sent.toString());

        game.screenOpen = false;
        assertFalse(w.mouseClicked(play.x0() + 3, play.y0() + 4, 0), "no clicks without the chat");
    }

    @Test
    void theAccentFollowsTheAlbumCover() throws Exception {
        PlayerWidget w = configured(new PlayerWidget(service, game));
        w.animations.set(false);
        service.start();
        source.play("Song", true, 30_000, 120_000, 10_000);
        source.listener.cover(service.state().trackKey(), png(0xD01010));
        assertNotNull(service.artwork());
        int accent = service.artwork().accent();
        assertTrue(((accent >> 16) & 0xFF) > 200 && ((accent >> 8) & 0xFF) < 120, Integer.toHexString(accent));
        Fakes.Graphics g = new Fakes.Graphics();
        w.render(g, context);
        assertTrue(g.fills.stream().anyMatch(f -> f[4] == accent), "the progress bar in the album colour");
    }

    @Test
    void theCoverIsATextureWhereLumoraCanMakeOne() throws Exception {
        List<String> uploads = new ArrayList<>();
        CoverTextures textures = new CoverTextures() {
            @Override
            public TextureRef upload(String name, int width, int height, int[] argb) {
                uploads.add(name + " " + width + "x" + height);
                return new TextureRef("lumora", "addon/spotify/" + name);
            }

            @Override
            public void release(String name) {
            }
        };
        PlayerWidget w = configured(new PlayerWidget(service, game, () -> 0, textures));
        service.start();
        source.play("Song", true, 30_000, 120_000, 10_000);
        source.listener.cover(service.state().trackKey(), png(0x2050D0));
        // the first cover turns in from the placeholder; after the flip it stays
        w.render(new Fakes.Graphics(), context);
        context.time += CoverPainter.FLIP_MILLIS;
        Fakes.Graphics g = new Fakes.Graphics();
        w.render(g, context);
        w.render(g, context);
        assertEquals(1, uploads.size(), "uploaded once, then reused: " + uploads);
        assertEquals("cover-0 128x128", uploads.get(0));
        assertEquals(2, g.textures.size());
        assertTrue(w.sharpCover());

        // a new song: the old cover stays for the flip, the new one gets the other slot
        source.play("Next", true, 0, 120_000, 10_000);
        source.listener.cover(service.state().trackKey(), png(0xD02020));
        context.time += 100;
        w.render(new Fakes.Graphics(), context);
        context.time += 400;
        w.render(new Fakes.Graphics(), context);
        assertEquals("cover-1 128x128", uploads.get(uploads.size() - 1), uploads.toString());

        // without runtime textures (older Lumora) the cover is drawn as cells
        PlayerWidget cells = configured(new PlayerWidget(service, game));
        Fakes.Graphics c = new Fakes.Graphics();
        cells.render(c, context);
        assertTrue(c.textures.isEmpty());
        assertTrue(c.fills.size() > 30, "cells");
        assertFalse(cells.sharpCover());
    }

    @Test
    void theVisualizerAsksForTheLoudnessOnlyWhileItIsShown() {
        PlayerWidget w = configured(new PlayerWidget(service, game));
        service.start();
        source.play("Song", true, 30_000, 120_000, 10_000);
        service.tick(context.time);
        assertFalse(source.meterOn);
        w.style.select("visualizer");
        w.render(new Fakes.Graphics(), context);
        service.tick(context.time);
        assertTrue(source.meterOn, "the meter runs while bars are drawn");
        assertEquals(-1f, service.level(context.time), "no measurement: the bars move on their own");
        source.canMeter = true;
        service.tick(context.time);
        source.listener.level(0.8f);
        assertTrue(service.level(context.time) > 0.5f);
        w.style.select("modern");
        context.time += 5_000;
        service.tick(context.time);
        assertFalse(source.meterOn, "stopped again when no bars are drawn");
    }

    @Test
    void barsFollowTheLoudnessAndRestWhenPaused() {
        float[] loud = Visualizer.heights(20, 1f, true, true, 1234);
        float[] quiet = Visualizer.heights(20, 0f, true, true, 1234);
        float[] paused = Visualizer.heights(20, -1f, false, true, 1234);
        double sumLoud = 0;
        double sumQuiet = 0;
        double sumPaused = 0;
        for (int i = 0; i < 20; i++) {
            sumLoud += loud[i];
            sumQuiet += quiet[i];
            sumPaused += paused[i];
            assertTrue(loud[i] > 0 && loud[i] <= 1);
        }
        assertTrue(sumLoud > sumQuiet * 2, "loud music, high bars");
        assertTrue(sumPaused < sumLoud / 3, "paused: low");
        assertEquals(java.util.Arrays.toString(Visualizer.heights(8, -1f, true, false, 1)),
                java.util.Arrays.toString(Visualizer.heights(8, -1f, true, false, 99_999)), "without animations: still");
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
