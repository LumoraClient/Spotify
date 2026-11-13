package dev.lumora.spotify.media;

import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Function;

/**
 * macOS: asks the Spotify app through its AppleScript interface (the official scripting dictionary of the app).
 * The script first checks whether Spotify runs, so it never starts the app by itself.
 */
public final class MacMediaSource extends PolledMediaSource {
    static final String SCRIPT = String.join("\n",
            "if application \"Spotify\" is running then",
            "  tell application \"Spotify\"",
            "    try",
            "      set t to current track",
            "      set p to (player position * 1000) as integer",
            "      return (player state as string) & tab & (name of t) & tab & (artist of t) & tab & (album of t)"
                    + " & tab & ((duration of t) as string) & tab & (p as string) & tab & (artwork url of t)"
                    + " & tab & (shuffling as string) & tab & (repeating as string)",
            "    on error",
            "      return \"idle\"",
            "    end try",
            "  end tell",
            "else",
            "  return \"closed\"",
            "end if");

    public MacMediaSource(ProcessRunner runner, Executor background, Executor clientThread,
                          Function<String, byte[]> download) {
        super(runner, background, clientThread, download);
    }

    @Override
    Reading read(long now) {
        return parse(runner.run(List.of("osascript", "-e", SCRIPT), TIMEOUT), now);
    }

    /**
     * Reading from the script output: state, title, artist, album, length, position, cover address, shuffle and
     * repeat (AppleScript only knows repeat on/off, shown as repeating the list).
     */
    static Reading parse(String output, long now) {
        if (output == null) {
            return Reading.NONE;
        }
        String line = output.strip();
        if (line.equals("closed")) {
            return Reading.NONE;
        }
        String[] f = line.split("\t", -1);
        if (f.length < 7) {
            // Spotify runs without a track
            return new Reading(new PlaybackState(true, "", "", "", false, -1, 0, 0), "", "");
        }
        boolean playing = f[0].equals("playing");
        Boolean shuffle = f.length > 7 && (f[7].strip().equals("true") || f[7].strip().equals("false")) ? f[7].strip().equals("true") : null;
        String repeat = f.length > 8 && (f[8].strip().equals("true") || f[8].strip().equals("false"))
                ? (f[8].strip().equals("true") ? PlaybackState.REPEAT_LIST : PlaybackState.REPEAT_OFF) : "";
        PlaybackState state = new PlaybackState(true, f[1], f[2], f[3], playing, number(f[5], -1),
                number(f[4], 0), playing ? now : 0, shuffle, repeat);
        String art = f[6].trim().startsWith("https://") ? f[6].trim() : "";
        return new Reading(state, art, "");
    }

    @Override
    List<String> commandLine(Command command) {
        String verb = switch (command) {
            case TOGGLE -> "playpause";
            case NEXT -> "next track";
            case PREVIOUS -> "previous track";
        };
        return List.of("osascript", "-e", "tell application \"Spotify\" to " + verb);
    }

    @Override
    List<String> seekLine(long millis) {
        return List.of("osascript", "-e", "tell application \"Spotify\" to set player position to (" + millis + " / 1000)");
    }

    @Override
    List<String> shuffleLine(boolean on) {
        return List.of("osascript", "-e", "tell application \"Spotify\" to set shuffling to " + on);
    }

    @Override
    List<String> repeatLine(String mode) {
        return List.of("osascript", "-e", "tell application \"Spotify\" to set repeating to " + !PlaybackState.REPEAT_OFF.equals(mode));
    }

    @Override
    public boolean repeatsTrack() {
        return false;
    }
}
