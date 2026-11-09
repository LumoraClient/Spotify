package dev.lumora.spotify.media;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Runs a short system command and returns its output. Blocks: call it on a background thread only. */
public interface ProcessRunner {
    /** Standard output of the command, or {@code null} if it failed, timed out or ended with an error code. */
    String run(List<String> command, long timeoutMillis);

    ProcessRunner SYSTEM = (command, timeoutMillis) -> {
        Process p;
        try {
            p = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        } catch (IOException | RuntimeException e) {
            return null;
        }
        try {
            p.getOutputStream().close();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            InputStream in = p.getInputStream();
            byte[] buffer = new byte[8192];
            long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
            while (true) {
                int available = in.available();
                if (available > 0) {
                    int n = in.read(buffer, 0, Math.min(buffer.length, available));
                    if (n > 0 && out.size() < 1024 * 1024) {
                        out.write(buffer, 0, n);
                    }
                    continue;
                }
                if (!p.isAlive()) {
                    out.write(in.readAllBytes());
                    break;
                }
                if (System.nanoTime() > end) {
                    return null;
                }
                Thread.sleep(10);
            }
            return p.exitValue() == 0 ? out.toString(StandardCharsets.UTF_8) : null;
        } catch (IOException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            p.destroy();
        }
    };
}
