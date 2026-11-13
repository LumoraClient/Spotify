package dev.lumora.spotify.media;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.Function;

/**
 * Linux: reads Spotify over MPRIS, the standard D-Bus interface of media players, with {@code dbus-send}.
 */
public final class LinuxMediaSource extends PolledMediaSource {
    static final String DEST = "org.mpris.MediaPlayer2.spotify";
    static final String PATH = "/org/mpris/MediaPlayer2";
    static final String PLAYER = "org.mpris.MediaPlayer2.Player";

    public LinuxMediaSource(ProcessRunner runner, Executor background, Executor clientThread,
                            Function<String, byte[]> download) {
        super(runner, background, clientThread, download);
    }

    private static List<String> call(String... args) {
        List<String> line = new ArrayList<>(List.of("dbus-send", "--print-reply", "--session", "--dest=" + DEST, PATH));
        line.addAll(List.of(args));
        return line;
    }

    @Override
    Reading read(long now) {
        return parse(runner.run(call("org.freedesktop.DBus.Properties.GetAll", "string:" + PLAYER), TIMEOUT), now);
    }

    /** Reading from the reply of {@code Properties.GetAll} on the player interface. */
    static Reading parse(String output, long now) {
        if (output == null) {
            return Reading.NONE;
        }
        Map<String, Object> values = values(output);
        String status = text(values.get("PlaybackStatus"));
        boolean playing = status.equals("Playing");
        long length = values.get("mpris:length") instanceof Long l ? l / 1000 : 0;
        long position = values.get("Position") instanceof Long l ? l / 1000 : -1;
        // optional in MPRIS: players that cannot shuffle or loop leave them out
        Boolean shuffle = values.get("Shuffle") instanceof Boolean b ? b : null;
        String repeat = switch (text(values.get("LoopStatus"))) {
            case "None" -> PlaybackState.REPEAT_OFF;
            case "Track" -> PlaybackState.REPEAT_TRACK;
            case "Playlist" -> PlaybackState.REPEAT_LIST;
            default -> "";
        };
        PlaybackState state = new PlaybackState(true, text(values.get("xesam:title")), text(values.get("xesam:artist")),
                text(values.get("xesam:album")), playing, position, length, playing ? now : 0, shuffle, repeat);
        String art = text(values.get("mpris:artUrl"));
        return new Reading(state, art.startsWith("https://") ? art : "", text(values.get("mpris:trackid")));
    }

    /**
     * Key/value pairs of a {@code dbus-send --print-reply} dictionary (nested dictionaries are flattened, string
     * arrays joined with ", ").
     */
    static Map<String, Object> values(String output) {
        Map<String, Object> values = new HashMap<>();
        String[] lines = output.split("\n");
        String previous = "";
        String key = null;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (previous.equals("dict entry(") && line.startsWith("string \"")) {
                key = unquote(line);
            } else if (line.startsWith("variant") && key != null) {
                String value = line.substring("variant".length()).trim();
                if (value.startsWith("array [")) {
                    // a list of strings (artists); the Metadata dictionary itself has no strings directly inside
                    List<String> items = new ArrayList<>();
                    int j = i + 1;
                    while (j < lines.length && lines[j].trim().startsWith("string \"")) {
                        items.add(unquote(lines[j].trim()));
                        j++;
                    }
                    if (!items.isEmpty()) {
                        values.put(key, String.join(", ", items));
                        i = j - 1;
                    }
                } else {
                    int space = value.indexOf(' ');
                    if (space > 0) {
                        String type = value.substring(0, space);
                        String raw = value.substring(space + 1).trim();
                        switch (type) {
                            case "string", "object" -> values.put(key, unquote(raw));
                            case "int64", "uint64", "int32", "uint32" -> values.put(key, number(raw, 0));
                            case "double" -> values.put(key, number(raw, 0));
                            case "boolean" -> values.put(key, raw.equals("true"));
                            default -> { }
                        }
                    }
                }
                key = null;
            }
            previous = line;
        }
        return values;
    }

    private static String unquote(String s) {
        int a = s.indexOf('"');
        int b = s.lastIndexOf('"');
        return a >= 0 && b > a ? s.substring(a + 1, b) : s;
    }

    private static String text(Object o) {
        return o instanceof String s ? s : "";
    }

    @Override
    List<String> commandLine(Command command) {
        return call(PLAYER + "." + switch (command) {
            case TOGGLE -> "PlayPause";
            case NEXT -> "Next";
            case PREVIOUS -> "Previous";
        });
    }

    @Override
    List<String> seekLine(long millis) {
        // SetPosition needs the track as an object path; older Spotify versions report a plain id instead
        String id = trackId;
        if (id == null || !id.startsWith("/")) {
            return null;
        }
        return call(PLAYER + ".SetPosition", "objpath:" + id, "int64:" + millis * 1000);
    }

    @Override
    List<String> shuffleLine(boolean on) {
        return call("org.freedesktop.DBus.Properties.Set", "string:" + PLAYER, "string:Shuffle", "variant:boolean:" + on);
    }

    @Override
    List<String> repeatLine(String mode) {
        String loop = switch (mode) {
            case PlaybackState.REPEAT_TRACK -> "Track";
            case PlaybackState.REPEAT_LIST -> "Playlist";
            default -> "None";
        };
        return call("org.freedesktop.DBus.Properties.Set", "string:" + PLAYER, "string:LoopStatus", "variant:string:" + loop);
    }
}
