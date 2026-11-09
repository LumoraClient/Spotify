package dev.lumora.spotify.media;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads complete lines from a helper process without blocking: only what {@link InputStream#available()} reports
 * is read, the rest of a line waits for the next call.
 */
final class LineBuffer {
    /** A line longer than this is dropped (protects against a runaway helper). */
    static final int MAX_LINE = 8 * 1024 * 1024;
    private static final int MAX_PER_CALL = 1024 * 1024;

    private final InputStream in;
    private final ByteArrayOutputStream line = new ByteArrayOutputStream();
    private final byte[] chunk = new byte[64 * 1024];
    private boolean dropping;

    LineBuffer(InputStream in) {
        this.in = in;
    }

    /** Complete lines that arrived since the last call (without line breaks). */
    List<String> read() throws IOException {
        List<String> lines = new ArrayList<>();
        int budget = MAX_PER_CALL;
        int available;
        while (budget > 0 && (available = in.available()) > 0) {
            int n = in.read(chunk, 0, Math.min(Math.min(available, chunk.length), budget));
            if (n <= 0) {
                break;
            }
            budget -= n;
            for (int i = 0; i < n; i++) {
                byte b = chunk[i];
                if (b == '\n') {
                    if (!dropping) {
                        String s = line.toString(StandardCharsets.UTF_8);
                        lines.add(s.endsWith("\r") ? s.substring(0, s.length() - 1) : s);
                    }
                    line.reset();
                    dropping = false;
                } else if (!dropping) {
                    line.write(b);
                    if (line.size() > MAX_LINE) {
                        line.reset();
                        dropping = true;
                    }
                }
            }
        }
        return lines;
    }
}
