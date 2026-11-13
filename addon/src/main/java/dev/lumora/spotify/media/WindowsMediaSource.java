package dev.lumora.spotify.media;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * Windows: a hidden PowerShell process reads the Spotify session from the Windows media controls
 * ({@code GlobalSystemMediaTransportControlsSessionManager}, the same data the volume flyout shows) and prints one
 * JSON line per change. Commands (play/pause, next, previous, seek) go to it line by line. The script ends by
 * itself when the game closes its input.
 */
public final class WindowsMediaSource implements MediaSource {
    static final String SCRIPT_RESOURCE = "/lumora-spotify/windows-media.ps1";
    /** Waiting times before the helper is started again after it ended (milliseconds). */
    static final long[] RESTART_DELAYS = {2_000, 5_000, 15_000, 30_000, 60_000};
    /**
     * The helper writes at least every 5 seconds; after this long without a line it hangs (e.g. the media controls of
     * Windows stopped answering) and is started again, so the widget never freezes on an old song.
     */
    static final long SILENCE_MILLIS = 15_000;

    private final Path script;
    private final Executor background;
    private final Executor clientThread;
    private Listener listener;
    private Process process;
    private LineBuffer lines;
    private OutputStream commands;
    private boolean starting;
    private boolean closed;
    private int failures;
    private long restartAt;
    private PlaybackState last = PlaybackState.DISCONNECTED;
    private String lastProblem;
    private long lastLineAt;
    private boolean meterWanted;
    private boolean meterAvailable;

    /**
     * @param script       where the helper script is written (inside the game's config folder)
     * @param background   for starting the process (may block briefly)
     * @param clientThread hands results back to the client thread
     */
    public WindowsMediaSource(Path script, Executor background, Executor clientThread) {
        this.script = script;
        this.background = background;
        this.clientThread = clientThread;
    }

    @Override
    public void start(Listener listener) {
        this.listener = listener;
        this.restartAt = 0;
    }

    @Override
    public void poll(long now) {
        if (closed || listener == null) {
            return;
        }
        Process p = process;
        if (p == null) {
            if (!starting && now >= restartAt) {
                launch();
            }
            return;
        }
        try {
            for (String line : lines.read()) {
                lastLineAt = now;
                handle(line, now);
            }
        } catch (IOException e) {
            problem("reading the media helper failed: " + e.getMessage());
        }
        if (lastLineAt == 0) {
            lastLineAt = now;
        }
        if (p.isAlive() && now - lastLineAt > SILENCE_MILLIS) {
            ended(now, "media helper did not answer for " + SILENCE_MILLIS / 1000 + " s, starting it again");
            return;
        }
        if (!p.isAlive()) {
            try {
                for (String line : lines.read()) {
                    handle(line, now);
                }
            } catch (IOException ignored) {
                // the process is gone anyway
            }
            ended(now, "media helper ended with code " + p.exitValue());
        }
    }

    private void launch() {
        starting = true;
        background.execute(() -> {
            Process started = null;
            String error = null;
            try {
                writeScript();
                started = new ProcessBuilder(command()).redirectErrorStream(true).start();
            } catch (IOException | RuntimeException e) {
                error = "could not start the media helper: " + e.getMessage();
            }
            Process result = started;
            String failure = error;
            clientThread.execute(() -> {
                starting = false;
                if (result == null) {
                    ended(System.currentTimeMillis(), failure);
                } else if (closed) {
                    stop(result);
                } else {
                    process = result;
                    lines = new LineBuffer(result.getInputStream());
                    commands = result.getOutputStream();
                    lastLineAt = 0;
                    if (meterWanted) {
                        send("meter on");
                    }
                }
            });
        });
    }

    /** Another helper command instead of PowerShell (tests). */
    List<String> testCommand;

    /** PowerShell of the system folder (not from PATH), hidden, without profile, only for this one script. */
    List<String> command() {
        if (testCommand != null) {
            return testCommand;
        }
        String root = System.getenv("SystemRoot");
        String exe = root == null || root.isEmpty() ? "powershell.exe"
                : Path.of(root, "System32", "WindowsPowerShell", "v1.0", "powershell.exe").toString();
        return Arrays.asList(exe, "-NoLogo", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden",
                "-ExecutionPolicy", "Bypass", "-File", script.toString());
    }

    private void writeScript() throws IOException {
        byte[] content;
        try (InputStream in = WindowsMediaSource.class.getResourceAsStream(SCRIPT_RESOURCE)) {
            if (in == null) {
                throw new IOException("missing " + SCRIPT_RESOURCE);
            }
            content = in.readAllBytes();
        }
        if (Files.isRegularFile(script) && Arrays.equals(Files.readAllBytes(script), content)) {
            return;
        }
        Files.createDirectories(script.getParent());
        Path tmp = script.resolveSibling(script.getFileName() + ".part");
        Files.write(tmp, content);
        Files.move(tmp, script, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    void handle(String line, long now) {
        String trimmed = line.trim();
        if (trimmed.startsWith("L ")) {
            // loudness of Spotify's audio session, 0..1000
            try {
                listener.level(Math.max(0, Math.min(1000, Integer.parseInt(trimmed.substring(2).trim()))) / 1000f);
            } catch (NumberFormatException ignored) {
                // a broken line: the next one comes in 50 ms
            }
            return;
        }
        if (!trimmed.startsWith("{")) {
            if (!trimmed.isEmpty()) {
                problem("media helper: " + trimmed);
            }
            return;
        }
        JsonObject o;
        try {
            JsonElement e = new JsonParser().parse(trimmed);
            if (!e.isJsonObject()) {
                return;
            }
            o = e.getAsJsonObject();
        } catch (RuntimeException e) {
            problem("media helper sent invalid data");
            return;
        }
        failures = 0;
        if (o.has("meter") && !o.has("connected")) {
            meterAvailable = bool(o, "meter");
            return;
        }
        if (o.has("error")) {
            problem("media helper: " + string(o, "error"));
        }
        PlaybackState state = parse(o, now);
        // every line is passed on, even an unchanged one: it corrects a control click that had no effect
        last = state;
        listener.state(state);
        if (o.has("cover") && state.hasTrack()) {
            String data = string(o, "cover");
            if (!data.isEmpty()) {
                try {
                    listener.cover(state.trackKey(), Base64.getDecoder().decode(data));
                } catch (IllegalArgumentException e) {
                    problem("media helper sent an invalid cover");
                }
            }
        }
    }

    /** Playback state from one line of the helper. */
    static PlaybackState parse(JsonObject o, long now) {
        if (!bool(o, "connected")) {
            return PlaybackState.DISCONNECTED;
        }
        boolean playing = bool(o, "playing");
        long updated = number(o, "updated", 0);
        // while playing the helper says when the position was valid (else the moment of arrival); paused the
        // position stands still and the time does not matter (0 keeps repeated lines equal)
        long positionAt = !playing ? 0 : updated > 0 && updated <= now + 1000 ? updated : now;
        JsonElement shuffle = o.get("shuffle");
        Boolean shuffleOn = shuffle != null && shuffle.isJsonPrimitive() && shuffle.getAsJsonPrimitive().isBoolean()
                ? shuffle.getAsBoolean() : null;
        return new PlaybackState(true, string(o, "title"), string(o, "artist"), string(o, "album"), playing,
                number(o, "position", -1), number(o, "length", 0), positionAt, shuffleOn, string(o, "repeat"));
    }

    private static String string(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
    }

    private static boolean bool(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean() && e.getAsBoolean();
    }

    private static long number(JsonObject o, String key, long fallback) {
        JsonElement e = o.get(key);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) {
            return fallback;
        }
        return e.getAsLong();
    }

    private void ended(long now, String reason) {
        Process p = process;
        process = null;
        lines = null;
        commands = null;
        if (p != null) {
            stop(p);
        }
        long delay = RESTART_DELAYS[Math.min(failures, RESTART_DELAYS.length - 1)];
        failures++;
        restartAt = now + delay;
        if (reason != null) {
            problem(reason);
        }
        if (!last.equals(PlaybackState.DISCONNECTED)) {
            last = PlaybackState.DISCONNECTED;
            listener.state(last);
        }
    }

    private void problem(String message) {
        // the same message again and again (helper restarting) only once in the log
        if (!message.equals(lastProblem)) {
            lastProblem = message;
            listener.problem(message);
        }
    }

    private void send(String line) {
        OutputStream out = commands;
        if (out == null) {
            return;
        }
        try {
            out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (IOException e) {
            problem("could not send to the media helper: " + e.getMessage());
        }
    }

    @Override
    public void command(Command command) {
        send(switch (command) {
            case TOGGLE -> "toggle";
            case NEXT -> "next";
            case PREVIOUS -> "previous";
        });
    }

    @Override
    public void seek(long millis) {
        send("seek " + Math.max(0, millis));
    }

    @Override
    public void shuffle(boolean on) {
        send(on ? "shuffle on" : "shuffle off");
    }

    @Override
    public void repeat(String mode) {
        if (PlaybackState.REPEAT_OFF.equals(mode) || PlaybackState.REPEAT_TRACK.equals(mode) || PlaybackState.REPEAT_LIST.equals(mode)) {
            send("repeat " + mode);
        }
    }

    @Override
    public void meter(boolean on) {
        if (on != meterWanted) {
            meterWanted = on;
            send(on ? "meter on" : "meter off");
        }
    }

    @Override
    public boolean canMeter() {
        return meterAvailable;
    }

    @Override
    public void retry() {
        failures = 0;
        if (process == null) {
            restartAt = 0;
        }
    }

    @Override
    public void close() {
        closed = true;
        Process p = process;
        process = null;
        lines = null;
        commands = null;
        if (p != null) {
            stop(p);
        }
    }

    private static void stop(Process p) {
        try {
            // closing the input ends the script on its own; destroy in case it hangs
            p.getOutputStream().close();
        } catch (IOException ignored) {
            // already closed
        }
        p.destroy();
    }
}
