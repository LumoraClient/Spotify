package dev.lumora.spotify.media;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reads the real Spotify app through the PowerShell helper (only reading, no commands). Runs only on Windows with
 * {@code LUMORA_SPOTIFY_LIVE=1} and a running Spotify that has a song loaded.
 */
@EnabledOnOs(OS.WINDOWS)
@EnabledIfEnvironmentVariable(named = "LUMORA_SPOTIFY_LIVE", matches = "1")
class WindowsLiveTest {
    @TempDir
    Path dir;

    @Test
    void readsTheSongAndCoverFromTheRunningSpotify() throws Exception {
        ConcurrentLinkedQueue<Runnable> clientThread = new ConcurrentLinkedQueue<>();
        ExecutorService background = Executors.newSingleThreadExecutor();
        Path script = dir.resolve("windows-media.ps1");
        WindowsMediaSource source = new WindowsMediaSource(script, background, clientThread::add);
        MediaSourceTest.Recorder r = new MediaSourceTest.Recorder();
        source.start(r);
        long end = System.currentTimeMillis() + 20_000;
        try {
            while (System.currentTimeMillis() < end && (r.images.isEmpty() || r.states.isEmpty())) {
                Runnable task;
                while ((task = clientThread.poll()) != null) {
                    task.run();
                }
                source.poll(System.currentTimeMillis());
                Thread.sleep(50);
            }
        } finally {
            source.close();
            background.shutdownNow();
        }
        assertTrue(Files.isRegularFile(script), "the helper script was written");
        assertTrue(!r.states.isEmpty(), "no state; problems: " + r.problems);
        PlaybackState last = r.states.get(r.states.size() - 1);
        System.out.println("LIVE state: " + last + " problems: " + r.problems);
        assertTrue(last.hasTrack(), "Spotify must run with a song: " + last);
        assertTrue(!r.images.isEmpty(), "no cover arrived");
        Cover cover = Cover.decode(r.images.get(0), 34);
        assertNotNull(cover, "the cover could not be decoded");
        System.out.println("LIVE cover: " + r.images.get(0).length + " bytes, centre pixel "
                + Integer.toHexString(cover.pixel(17, 17)));
    }
}
