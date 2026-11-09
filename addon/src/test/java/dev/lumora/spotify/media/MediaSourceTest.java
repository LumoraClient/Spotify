package dev.lumora.spotify.media;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MediaSourceTest {
    static final class Recorder implements MediaSource.Listener {
        final List<PlaybackState> states = new ArrayList<>();
        final List<String> covers = new ArrayList<>();
        final List<byte[]> images = new ArrayList<>();
        final List<String> problems = new ArrayList<>();

        @Override
        public void state(PlaybackState state) {
            states.add(state);
        }

        @Override
        public void cover(String trackKey, byte[] image) {
            covers.add(trackKey);
            images.add(image);
        }

        @Override
        public void problem(String message) {
            problems.add(message);
        }
    }

    @Test
    void thePositionMovesOnWhilePlayingAndStopsAtTheEnd() {
        PlaybackState s = new PlaybackState(true, " Song ", "Artist", "Album", true, 10_000, 60_000, 1_000);
        assertEquals("Song", s.title(), "trimmed");
        assertEquals(15_000, s.position(6_000));
        assertEquals(60_000, s.position(500_000), "never past the end");
        assertEquals(0.25f, s.progress(6_000), 1e-6);
        PlaybackState paused = s.withPlaying(false, 6_000);
        assertEquals(15_000, paused.position(99_000), "paused it stands still");
        assertEquals(15_000, paused.withPlaying(true, 99_000).position(99_000));
        assertEquals("3:05", PlaybackState.time(185_400));
        assertFalse(PlaybackState.DISCONNECTED.hasTrack());
        assertFalse(new PlaybackState(true, "", "", "", false, -1, 0, 0).hasTrack(), "Spotify open, no song");
    }

    @Test
    void aWindowsLineBecomesAPlaybackState() {
        long now = 1_000_000;
        PlaybackState s = WindowsMediaSource.parse(new JsonParser().parse(
                "{\"connected\":true,\"title\":\"Lets get it\",\"artist\":\"NG\\u00d8\",\"album\":\"A\",\"playing\":true,"
                        + "\"position\":70403,\"length\":159429,\"updated\":999000}").getAsJsonObject(), now);
        assertEquals("NGØ", s.artist());
        assertTrue(s.playing());
        assertEquals(70_403 + 1_000, s.position(now), "position plus the time since Windows reported it");
        PlaybackState paused = WindowsMediaSource.parse(new JsonParser().parse(
                "{\"connected\":true,\"title\":\"T\",\"artist\":\"\",\"album\":\"\",\"playing\":false,\"position\":5,"
                        + "\"length\":9,\"updated\":0}").getAsJsonObject(), now);
        assertEquals(0, paused.positionAt(), "repeated lines while paused stay equal");
        assertEquals(PlaybackState.DISCONNECTED,
                WindowsMediaSource.parse(new JsonParser().parse("{\"connected\":false}").getAsJsonObject(), now));
        PlaybackState future = WindowsMediaSource.parse(new JsonParser().parse(
                "{\"connected\":true,\"title\":\"T\",\"playing\":true,\"position\":0,\"length\":9000,"
                        + "\"updated\":9999999}").getAsJsonObject(), now);
        assertEquals(now, future.positionAt(), "a time in the future is not trusted");
    }

    @Test
    void theWindowsSourcePassesStatesCoversAndProblemsOn() {
        WindowsMediaSource source = new WindowsMediaSource(Path.of("unused.ps1"), Runnable::run, Runnable::run);
        Recorder r = new Recorder();
        source.start(r);
        byte[] png = {(byte) 0x89, 'P', 'N', 'G'};
        source.handle("{\"connected\":true,\"title\":\"T\",\"artist\":\"A\",\"album\":\"B\",\"playing\":false,"
                + "\"position\":1,\"length\":2,\"updated\":0,\"cover\":\"" + Base64.getEncoder().encodeToString(png) + "\"}", 5);
        source.handle("{\"connected\":true,\"title\":\"T\",\"artist\":\"A\",\"album\":\"B\",\"playing\":false,"
                + "\"position\":1,\"length\":2,\"updated\":0}", 6);
        source.handle("Add-Type : something went wrong", 7);
        source.handle("Add-Type : something went wrong", 8);
        source.handle("{broken", 9);
        assertEquals(2, r.states.size(), "every line is passed on, also an unchanged one");
        assertEquals(List.of("T\u0000A\u0000B"), r.covers);
        assertArrayEquals(png, r.images.get(0));
        assertEquals(List.of("media helper: Add-Type : something went wrong", "media helper sent invalid data"), r.problems,
                "a repeated message is logged once");
    }

    @Test
    void thePowerShellCommandComesFromTheSystemFolderAndOnlyRunsTheScript() {
        WindowsMediaSource source = new WindowsMediaSource(Path.of("x", "windows-media.ps1"), Runnable::run, Runnable::run);
        List<String> command = source.command();
        assertTrue(command.get(0).endsWith("powershell.exe"));
        assertTrue(command.containsAll(List.of("-NoProfile", "-NonInteractive", "-File")));
        assertEquals(Path.of("x", "windows-media.ps1").toString(), command.get(command.size() - 1));
        assertNull(WindowsMediaSource.class.getResource("/missing.ps1"));
        assertTrue(WindowsMediaSource.class.getResource(WindowsMediaSource.SCRIPT_RESOURCE) != null, "script is packed");
    }

    /** A pipe stand-in: hands out only the bytes that were "sent" so far. */
    static final class Pipe extends InputStream {
        private final java.io.ByteArrayOutputStream sent = new java.io.ByteArrayOutputStream();
        private int read;

        void send(String s) {
            sent.writeBytes(s.getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public int read() {
            byte[] b = sent.toByteArray();
            return read < b.length ? b[read++] & 0xFF : -1;
        }

        @Override
        public int available() {
            return sent.size() - read;
        }
    }

    @Test
    void linesAreReadWithoutBlockingAndPartialLinesWait() throws IOException {
        Pipe pipe = new Pipe();
        LineBuffer lines = new LineBuffer(pipe);
        pipe.send("first\r\nsec");
        assertEquals(List.of("first"), lines.read());
        assertEquals(List.of(), lines.read(), "nothing new, no blocking");
        pipe.send("ond\nä\n");
        assertEquals(List.of("second", "ä"), lines.read());
    }

    @Test
    void macOutputIsParsed() {
        PolledMediaSource.Reading r = MacMediaSource.parse(
                "playing\tSong\tArtist\tAlbum\t215000\t42500\thttps://i.scdn.co/image/abc\n", 7_000);
        assertTrue(r.state().playing());
        assertEquals("Song", r.state().title());
        assertEquals(215_000, r.state().length());
        assertEquals(42_500, r.state().position(7_000));
        assertEquals("https://i.scdn.co/image/abc", r.artUrl());
        assertFalse(MacMediaSource.parse("closed", 0).state().connected());
        assertFalse(MacMediaSource.parse(null, 0).state().connected());
        PolledMediaSource.Reading idle = MacMediaSource.parse("idle", 0);
        assertTrue(idle.state().connected() && !idle.state().hasTrack());
        assertEquals("", MacMediaSource.parse("paused\tS\tA\tB\t1\t0\thttp://insecure", 0).artUrl(), "only https");
    }

    @Test
    void mprisRepliesAreParsed() {
        String reply = String.join("\n",
                "method return time=1700000000.1 sender=:1.84 -> destination=:1.200 serial=1234 reply_serial=2",
                "   array [",
                "      dict entry(",
                "         string \"PlaybackStatus\"",
                "         variant             string \"Playing\"",
                "      )",
                "      dict entry(",
                "         string \"Metadata\"",
                "         variant             array [",
                "               dict entry(",
                "                  string \"mpris:trackid\"",
                "                  variant                      object path \"/com/spotify/track/4uLU6hMCjMI75M1A2tKUQC\"",
                "               )",
                "               dict entry(",
                "                  string \"mpris:length\"",
                "                  variant                      uint64 213573000",
                "               )",
                "               dict entry(",
                "                  string \"mpris:artUrl\"",
                "                  variant                      string \"https://i.scdn.co/image/ab67\"",
                "               )",
                "               dict entry(",
                "                  string \"xesam:artist\"",
                "                  variant                      array [",
                "                        string \"Rick Astley\"",
                "                        string \"Someone\"",
                "                     ]",
                "               )",
                "               dict entry(",
                "                  string \"xesam:title\"",
                "                  variant                      string \"Never Gonna Give You Up\"",
                "               )",
                "            ]",
                "      )",
                "      dict entry(",
                "         string \"Position\"",
                "         variant             int64 30000000",
                "      )",
                "   ]");
        PolledMediaSource.Reading r = LinuxMediaSource.parse(reply, 100);
        assertEquals("Never Gonna Give You Up", r.state().title());
        assertEquals("Rick Astley, Someone", r.state().artist());
        assertEquals(213_573, r.state().length());
        assertEquals(30_000, r.state().position(100));
        assertTrue(r.state().playing());
        assertEquals("https://i.scdn.co/image/ab67", r.artUrl());
        assertEquals("/com/spotify/track/4uLU6hMCjMI75M1A2tKUQC", r.trackId());
        assertFalse(LinuxMediaSource.parse(null, 0).state().connected(), "Spotify not running: dbus-send fails");
    }

    @Test
    void polledSourcesRunCommandsAndFetchTheCoverOncePerTrack() {
        List<List<String>> ran = new ArrayList<>();
        List<String> downloads = new ArrayList<>();
        String[] output = {"paused\tSong\tArtist\tAlbum\t1000\t0\thttps://i.scdn.co/image/a"};
        ProcessRunner runner = (command, timeout) -> {
            ran.add(command);
            return command.get(2).startsWith("if application") ? output[0] : "";
        };
        MacMediaSource source = new MacMediaSource(runner, Runnable::run, Runnable::run, url -> {
            downloads.add(url);
            return new byte[]{1};
        });
        Recorder r = new Recorder();
        source.start(r);
        source.poll(0);
        source.poll(10);
        assertEquals(1, ran.size(), "once a second");
        source.poll(PolledMediaSource.INTERVAL);
        assertEquals(List.of("https://i.scdn.co/image/a"), downloads, "same track: the cover is not loaded again");
        source.command(MediaSource.Command.NEXT);
        assertEquals(List.of("osascript", "-e", "tell application \"Spotify\" to next track"), ran.get(ran.size() - 1));
        source.poll(PolledMediaSource.INTERVAL + 1);
        assertEquals(4, ran.size(), "after a command the state is read again right away");
        source.close();
        source.poll(99_999);
        assertEquals(4, ran.size());
        assertEquals(List.of("Song\u0000Artist\u0000Album"), r.covers);
    }
}
