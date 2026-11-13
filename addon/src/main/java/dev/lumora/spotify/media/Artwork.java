package dev.lumora.spotify.media;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Album cover of one track: a square picture of {@link #SIZE} pixels (drawn as a texture where Lumora can make
 * textures, API 1.8), smaller grids of coloured cells for older Lumora versions, and the cover's main colour for the
 * "album colour" look. Immutable apart from the cached grids.
 */
public final class Artwork {
    /** Side length of the picture kept for the texture. */
    public static final int SIZE = 128;
    private static final AtomicLong IDS = new AtomicLong();

    private final int[] pixels;
    private final int accent;
    private final long id = IDS.incrementAndGet();
    private final Map<Integer, Cover> grids = new HashMap<>();
    private final Map<Integer, int[]> rounded = new HashMap<>();

    Artwork(int[] pixels) {
        if (pixels.length != SIZE * SIZE) {
            throw new IllegalArgumentException("expected " + SIZE * SIZE + " pixels");
        }
        this.pixels = pixels.clone();
        this.accent = accent(this.pixels);
    }

    /** Decodes a PNG or JPEG (centre square of a non-square picture); {@code null} if it is no readable picture. */
    public static Artwork decode(byte[] data) {
        if (data == null || data.length == 0 || data.length > Cover.MAX_BYTES) {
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
        int[] source = image.getRGB((image.getWidth() - side) / 2, (image.getHeight() - side) / 2, side, side, null, 0, side);
        return new Artwork(side >= SIZE ? Cover.average(source, side, SIZE) : upscale(source, side));
    }

    /** Test pictures and the editor example. */
    public static Artwork of(int[] pixels) {
        return new Artwork(pixels);
    }

    /** Small covers (Spotify sends 300 px, other players may send less): nearest neighbour up to {@link #SIZE}. */
    private static int[] upscale(int[] source, int side) {
        int[] out = new int[SIZE * SIZE];
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                out[y * SIZE + x] = 0xFF000000 | source[(y * side / SIZE) * side + x * side / SIZE];
            }
        }
        return out;
    }

    /** Different for every decoded picture (to notice a new cover cheaply). */
    public long id() {
        return id;
    }

    /** The picture, {@link #SIZE} x {@link #SIZE}, opaque ARGB. Do not change it. */
    public int[] pixels() {
        return pixels;
    }

    /** The cover's most striking colour, bright enough to read on a dark widget. */
    public int accent() {
        return accent;
    }

    /** The cover as {@code size} x {@code size} cells (for Lumora versions without runtime textures). */
    public synchronized Cover grid(int size) {
        return grids.computeIfAbsent(size, s -> new Cover(s, Cover.average(pixels, SIZE, s)));
    }

    /** Like {@link #grid(int)} with rounded corners ({@code radius} in cells): cells outside are see-through. */
    public synchronized Cover grid(int size, int radius) {
        int r = Math.max(0, Math.min(radius, size / 2));
        if (r == 0) {
            return grid(size);
        }
        return grids.computeIfAbsent(size * 1000 + r, k -> {
            int[] cells = Cover.average(pixels, SIZE, size);
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    int alpha = cornerAlpha(x, y, size, r);
                    if (alpha < 255) {
                        cells[y * size + x] = alpha << 24 | (cells[y * size + x] & 0xFFFFFF);
                    }
                }
            }
            return new Cover(size, cells);
        });
    }

    /**
     * The picture with rounded corners ({@code radius} in picture pixels, 0 = square): pixels outside are transparent,
     * the edge pixels half transparent.
     */
    public synchronized int[] rounded(int radius) {
        int r = Math.max(0, Math.min(radius, SIZE / 2));
        if (r == 0) {
            return pixels;
        }
        return rounded.computeIfAbsent(r, k -> {
            int[] out = pixels.clone();
            for (int y = 0; y < SIZE; y++) {
                for (int x = 0; x < SIZE; x++) {
                    int alpha = cornerAlpha(x, y, SIZE, k);
                    if (alpha < 255) {
                        out[y * SIZE + x] = alpha << 24 | (out[y * SIZE + x] & 0xFFFFFF);
                    }
                }
            }
            return out;
        });
    }

    /** 255 inside a rounded square of {@code size} with corner radius {@code r}, 0 outside, in between at the edge. */
    public static int cornerAlpha(int x, int y, int size, int r) {
        float cx = x < r ? r : x >= size - r ? size - r - 1 : -1;
        float cy = y < r ? r : y >= size - r ? size - r - 1 : -1;
        if (cx < 0 || cy < 0) {
            return 255;
        }
        double d = Math.hypot(x - cx, y - cy);
        double edge = r - 0.5;
        if (d <= edge - 0.5) {
            return 255;
        }
        if (d >= edge + 0.5) {
            return 0;
        }
        return (int) Math.round(255 * (edge + 0.5 - d));
    }

    /**
     * Main colour: the hue with the most saturated and bright pixels (12 hue groups), averaged over its pixels and
     * lifted so it reads on a dark background. A grey cover gives a light grey.
     */
    static int accent(int[] pixels) {
        double[] weight = new double[12];
        double[] red = new double[12];
        double[] green = new double[12];
        double[] blue = new double[12];
        float[] hsv = new float[3];
        for (int i = 0; i < pixels.length; i += 3) {
            int c = pixels[i];
            int r = (c >> 16) & 0xFF;
            int g = (c >> 8) & 0xFF;
            int b = c & 0xFF;
            java.awt.Color.RGBtoHSB(r, g, b, hsv);
            double w = hsv[1] * hsv[1] * hsv[2];
            if (hsv[2] < 0.15f || hsv[1] < 0.18f) {
                continue;
            }
            int bin = Math.min(11, (int) (hsv[0] * 12));
            weight[bin] += w;
            red[bin] += r * w;
            green[bin] += g * w;
            blue[bin] += b * w;
        }
        int best = 0;
        double total = 0;
        for (int i = 0; i < 12; i++) {
            total += weight[i];
            if (weight[i] > weight[best]) {
                best = i;
            }
        }
        // hardly any colour in the picture
        if (total < pixels.length / 3.0 * 0.01) {
            return 0xFFD0D0D0;
        }
        int r = (int) (red[best] / weight[best]);
        int g = (int) (green[best] / weight[best]);
        int b = (int) (blue[best] / weight[best]);
        java.awt.Color.RGBtoHSB(r, g, b, hsv);
        float s = Math.max(0.45f, Math.min(0.9f, hsv[1]));
        float v = Math.max(0.85f, hsv[2]);
        return 0xFF000000 | (java.awt.Color.HSBtoRGB(hsv[0], s, v) & 0xFFFFFF);
    }
}
