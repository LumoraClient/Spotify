package dev.lumora.spotify.media;

import com.google.gson.JsonParser;
import dev.lumora.spotify.Fakes;
import dev.lumora.spotify.SpotifyService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Shuffle, repeat, the loudness for the visualizer, the helper watchdog and the big cover (LumoraSpotify 1.1). */
class ModesAndLevelTest {
    @TempDir
    Path dir;

    static final class Levels implements MediaSource.Listener {
        final List<PlaybackState> states = new ArrayList<>();
        final List<String> problems = new ArrayList<>();
        final List<Float> levels = new ArrayList<>();

        @Override
        public void state(PlaybackState state) {
            states.add(state);
        }

        @Override
        public void cover(String trackKey, byte[] image) {
        }

        @Override
        public void problem(String message) {
            problems.add(message);
        }

        @Override
        public void level(float peak) {
            levels.add(peak);
        }
    }

    @Test
    void windowsLinesCarryShuffleRepeatAndTheLoudness() {
        PlaybackState s = WindowsMediaSource.parse(new JsonParser().parse("{\"connected\":true,\"title\":\"T\",\"playing\":true,"
                + "\"position\":1,\"length\":2,\"updated\":0,\"shuffle\":true,\"repeat\":\"track\"}").getAsJsonObject(), 5);
        assertEquals(Boolean.TRUE, s.shuffle());
        assertEquals(PlaybackState.REPEAT_TRACK, s.repeat());
        PlaybackState unknown = WindowsMediaSource.parse(new JsonParser().parse("{\"connected\":true,\"title\":\"T\","
                + "\"shuffle\":null,\"repeat\":null}").getAsJsonObject(), 5);
        assertNull(unknown.shuffle(), "the app does not say: no shuffle button");
        assertFalse(unknown.knowsRepeat());

        WindowsMediaSource source = new WindowsMediaSource(dir.resolve("x.ps1"), Runnable::run, Runnable::run);
        Levels r = new Levels();
        source.start(r);
        assertFalse(source.canMeter());
        source.handle("{\"meter\":true}", 1);
        assertTrue(source.canMeter(), "the helper could build its meter");
        assertTrue(r.states.isEmpty(), "the meter line is no playback state");
        source.handle("L 500", 2);
        source.handle("L 1200", 3);
        source.handle("L x", 4);
        assertEquals(List.of(0.5f, 1f), r.levels);
        assertTrue(r.problems.isEmpty(), r.problems.toString());
    }

    @Test
    void macAndLinuxReportShuffleAndRepeatToo() {
        PolledMediaSource.Reading mac = MacMediaSource.parse("playing\tS\tA\tB\t1000\t0\thttps://x\ttrue\tfalse", 0);
        assertEquals(Boolean.TRUE, mac.state().shuffle());
        assertEquals(PlaybackState.REPEAT_OFF, mac.state().repeat());
        assertEquals(PlaybackState.REPEAT_LIST, MacMediaSource.parse("playing\tS\tA\tB\t1\t0\t\tfalse\ttrue", 0).state().repeat());
        assertNull(MacMediaSource.parse("playing\tS\tA\tB\t1\t0\thttps://x", 0).state().shuffle(), "older output");
        MacMediaSource m = new MacMediaSource(ProcessRunner.SYSTEM, Runnable::run, Runnable::run, a -> null);
        assertFalse(m.repeatsTrack(), "AppleScript: repeat is only on or off");
        assertTrue(String.join(" ", m.shuffleLine(true)).contains("set shuffling to true"));
        assertTrue(String.join(" ", m.repeatLine(PlaybackState.REPEAT_LIST)).contains("set repeating to true"));

        String reply = String.join("\n",
                "method return time=1 sender=:1.2 -> destination=:1.3 serial=4 reply_serial=2",
                "   array [",
                "      dict entry(",
                "         string \"Shuffle\"",
                "         variant             boolean true",
                "      )",
                "      dict entry(",
                "         string \"LoopStatus\"",
                "         variant             string \"Playlist\"",
                "      )",
                "      dict entry(",
                "         string \"PlaybackStatus\"",
                "         variant             string \"Paused\"",
                "      )",
                "   ]");
        PlaybackState linux = LinuxMediaSource.parse(reply, 0).state();
        assertEquals(Boolean.TRUE, linux.shuffle());
        assertEquals(PlaybackState.REPEAT_LIST, linux.repeat());
        LinuxMediaSource l = new LinuxMediaSource(ProcessRunner.SYSTEM, Runnable::run, Runnable::run, a -> null);
        assertTrue(String.join(" ", l.repeatLine(PlaybackState.REPEAT_TRACK)).endsWith("string:LoopStatus variant:string:Track"));
    }

    @Test
    void repeatCyclesAndSkipsTheSongStepWhereTheAppCannot() {
        Fakes.Source source = new Fakes.Source();
        SpotifyService service = new SpotifyService(() -> source, Runnable::run, Runnable::run, m -> { });
        service.start();
        service.tick(1_000);
        source.playWithModes("Song", true, false, PlaybackState.REPEAT_OFF);
        service.cycleRepeat();
        service.cycleRepeat();
        service.cycleRepeat();
        assertEquals(List.of("REPEAT list", "REPEAT track", "REPEAT none"), source.sent);
        source.sent.clear();
        source.repeatsTrack = false;
        service.cycleRepeat();
        service.cycleRepeat();
        assertEquals(List.of("REPEAT list", "REPEAT none"), source.sent, "macOS: only on and off");
        source.sent.clear();
        // after the hold time of the clicks the app's own state counts again
        service.tick(10_000);
        source.play("Song", true, 0, 1_000, 10_000);
        service.toggleShuffle();
        service.cycleRepeat();
        assertTrue(source.sent.isEmpty(), "nothing to switch while the app does not report the modes");
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void aHelperThatStopsAnsweringIsStartedAgain() {
        WindowsMediaSource source = new WindowsMediaSource(dir.resolve("windows-media.ps1"), Runnable::run, Runnable::run);
        // a helper that runs but never writes a line
        source.testCommand = List.of("cmd.exe", "/c", "ping -n 30 127.0.0.1 >nul");
        MediaSourceTest.Recorder r = new MediaSourceTest.Recorder();
        source.start(r);
        source.poll(0);
        source.poll(1_000);
        assertTrue(r.problems.isEmpty(), r.problems.toString());
        source.poll(1_000 + WindowsMediaSource.SILENCE_MILLIS + 1);
        assertTrue(r.problems.stream().anyMatch(p -> p.contains("did not answer")), r.problems.toString());
        source.close();
    }

    @Test
    void theBigCoverKeepsItsColourAndRoundsItsCorners() {
        int n = Artwork.SIZE;
        int[] blue = new int[n * n];
        java.util.Arrays.fill(blue, 0xFF1040C0);
        Artwork a = Artwork.of(blue);
        int accent = a.accent();
        assertTrue((accent & 0xFF) > 200 && ((accent >> 16) & 0xFF) < 120, Integer.toHexString(accent));
        int[] grey = new int[n * n];
        java.util.Arrays.fill(grey, 0xFF606060);
        assertEquals(0xFFD0D0D0, Artwork.of(grey).accent(), "a grey cover gives light grey");

        int[] round = a.rounded(16);
        assertEquals(0, round[0] >>> 24, "corner is see-through");
        assertEquals(0xFF, round[n / 2 * n + n / 2] >>> 24, "middle stays");
        assertEquals(0xFF, a.pixels()[0] >>> 24, "the original is not changed");
        Cover cells = a.grid(20, 4);
        assertEquals(20, cells.size());
        assertEquals(0, cells.pixel(0, 0) >>> 24);
        assertEquals(0xFF, cells.pixel(10, 10) >>> 24);
        assertTrue(a.id() != Artwork.of(blue).id(), "every picture has its own id");
    }
}
