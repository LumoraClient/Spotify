package dev.lumora.spotify;

import dev.lumora.spotify.media.PlaybackState;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpotifyServiceTest {
    private final Fakes.Source source = new Fakes.Source();
    private final List<String> log = new ArrayList<>();
    private final SpotifyService service = new SpotifyService(() -> source, Runnable::run, Runnable::run, log::add);

    private static byte[] png(int argb) throws IOException {
        BufferedImage image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                image.setRGB(x, y, argb);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    @Test
    void aClickShowsTheNewStateRightAwayUntilSpotifyCatchesUp() {
        service.start();
        service.tick(1_000);
        source.play("Song", true, 0, 100_000, 1_000);
        service.togglePlayback();
        assertEquals(List.of("TOGGLE"), source.sent);
        assertFalse(service.state().playing(), "paused at once");
        // Spotify still reports "playing" for a moment: that is ignored while the click is fresh
        source.play("Song", true, 50, 100_000, 1_000);
        assertFalse(service.state().playing());
        service.tick(1_000 + SpotifyService.HOLD_MILLIS + 1);
        source.play("Song", true, 3_000, 100_000, 4_000);
        assertTrue(service.state().playing(), "the click had no effect: the real state wins afterwards");

        service.seek(0.5f);
        assertEquals("SEEK 50000", source.sent.get(1));
        assertEquals(50_000, service.state().position(service.state().positionAt()));
    }

    @Test
    void theCoverBelongsToItsTrackAndNewTracksAreReported() throws IOException {
        List<String> started = new ArrayList<>();
        service.onTrackChange(s -> started.add(s.title()));
        service.start();
        source.play("One", true, 0, 10_000, 0);
        source.play("One", false, 10, 10_000, 0);
        assertEquals(List.of("One"), started, "pause is no new track");
        String one = service.state().trackKey();
        source.play("Two", true, 0, 10_000, 0);
        source.listener.cover(one, png(0xFFFF0000));
        assertNull(service.cover(), "a late cover of the previous track is not shown");
        source.listener.cover(service.state().trackKey(), png(0xFF00FF00));
        assertEquals(0xFF00FF00, service.cover().pixel(5, 5));
        source.play("One", true, 0, 10_000, 0);
        assertEquals(0xFFFF0000, service.cover().pixel(0, 0), "known covers come from the cache");
        source.listener.state(PlaybackState.DISCONNECTED);
        assertNull(service.cover());
        source.listener.cover("x", new byte[]{1});
        assertEquals(List.of("could not read the cover picture"), log);
        assertEquals(List.of("One", "Two", "One"), started);
        service.stop();
        assertTrue(source.closed);
        assertFalse(service.running());
    }
}
