package dev.lumora.spotify.media;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;

/**
 * Album cover reduced to a small square of colours. The Lumora API draws textures only from resource packs, so
 * the cover is drawn as a grid of filled cells; {@link #rows} holds it as runs of equal colour to keep the
 * number of draw calls low.
 */
public final class Cover {
    /** Largest picture that is downloaded or decoded. */
    static final int MAX_BYTES = 4 * 1024 * 1024;

    private final int size;
    private final int[] pixels;
    private final int[][] rows;

    Cover(int size, int[] pixels) {
        if (pixels.length != size * size) {
            throw new IllegalArgumentException("expected " + size * size + " pixels");
        }
        this.size = size;
        this.pixels = pixels.clone();
        this.rows = new int[size][];
        for (int y = 0; y < size; y++) {
            rows[y] = runs(pixels, y * size, size);
        }
    }

    /** Side length in cells. */
    public int size() {
        return size;
    }

    public int pixel(int x, int y) {
        return pixels[y * size + x];
    }

    /** Runs of row {@code y} as {@code [start, length, argb, start, length, argb, ...]}. */
    public int[] row(int y) {
        return rows[y];
    }

    private static int[] runs(int[] pixels, int offset, int size) {
        int[] tmp = new int[size * 3];
        int n = 0;
        int x = 0;
        while (x < size) {
            int c = pixels[offset + x];
            int start = x;
            while (x < size && pixels[offset + x] == c) {
                x++;
            }
            tmp[n++] = start;
            tmp[n++] = x - start;
            tmp[n++] = c;
        }
        int[] out = new int[n];
        System.arraycopy(tmp, 0, out, 0, n);
        return out;
    }

    /**
     * Decodes a PNG or JPEG and averages it down to {@code size} x {@code size} cells (a non-square picture is
     * cropped to its centre). Returns {@code null} if the data is no readable picture.
     */
    public static Cover decode(byte[] data, int size) {
        if (data == null || data.length == 0 || data.length > MAX_BYTES) {
            return null;
        }
        BufferedImage image;
        try {
            image = ImageIO.read(new ByteArrayInputStream(data));
        } catch (IOException | RuntimeException e) {
            return null;
        }
        if (image == null || image.getWidth() <= 0 || image.getHeight() <= 0) {
            return null;
        }
        int side = Math.min(image.getWidth(), image.getHeight());
        int ox = (image.getWidth() - side) / 2;
        int oy = (image.getHeight() - side) / 2;
        int[] source = image.getRGB(ox, oy, side, side, null, 0, side);
        return new Cover(size, average(source, side, size));
    }

    /** Box filter from {@code side} x {@code side} down to {@code size} x {@code size}; always opaque. */
    static int[] average(int[] source, int side, int size) {
        int[] out = new int[size * size];
        for (int cy = 0; cy < size; cy++) {
            int y0 = cy * side / size;
            int y1 = Math.max(y0 + 1, (cy + 1) * side / size);
            for (int cx = 0; cx < size; cx++) {
                int x0 = cx * side / size;
                int x1 = Math.max(x0 + 1, (cx + 1) * side / size);
                long r = 0;
                long g = 0;
                long b = 0;
                int n = 0;
                for (int y = y0; y < y1 && y < side; y++) {
                    for (int x = x0; x < x1 && x < side; x++) {
                        int c = source[y * side + x];
                        r += (c >> 16) & 0xFF;
                        g += (c >> 8) & 0xFF;
                        b += c & 0xFF;
                        n++;
                    }
                }
                n = Math.max(1, n);
                out[cy * size + cx] = 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
            }
        }
        return out;
    }

    /**
     * Downloads the cover picture Spotify names (only {@code https}, at most {@link #MAX_BYTES}). Blocking: call it on
     * a background thread. Returns {@code null} on any error.
     */
    public static byte[] download(String address) {
        if (address == null || !address.startsWith("https://")) {
            return null;
        }
        try {
            URL url = URI.create(address).toURL();
            HttpURLConnection c = (HttpURLConnection) url.openConnection();
            c.setConnectTimeout(5000);
            c.setReadTimeout(5000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "LumoraSpotify");
            try {
                if (c.getResponseCode() != 200) {
                    return null;
                }
                try (InputStream in = c.getInputStream()) {
                    byte[] data = in.readNBytes(MAX_BYTES + 1);
                    return data.length > MAX_BYTES ? null : data;
                }
            } finally {
                c.disconnect();
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
