package dev.lumora.spotify.widget;

import dev.lumora.api.render.HudGraphics;
import dev.lumora.spotify.media.Cover;

/** Small drawing helpers: pixel icons, the cover grid, running text and half-size text. */
final class Draw {
    static final String[] PLAY = {
            "#.......",
            "###.....",
            "#####...",
            "#######.",
            "#######.",
            "#####...",
            "###.....",
            "#.......",
    };
    static final String[] PAUSE = {
            ".##..##.",
            ".##..##.",
            ".##..##.",
            ".##..##.",
            ".##..##.",
            ".##..##.",
            ".##..##.",
            ".##..##.",
    };
    static final String[] NEXT = {
            "#.....##",
            "##....##",
            "###...##",
            "####..##",
            "####..##",
            "###...##",
            "##....##",
            "#.....##",
    };
    static final String[] PREVIOUS = mirror(NEXT);
    /** Music note for the empty cover. */
    static final String[] NOTE = {
            "....######",
            "....######",
            "....#....#",
            "....#....#",
            "....#....#",
            "....#....#",
            "..###..###",
            ".####.####",
            ".####.####",
            "..##...##.",
    };

    static final String[] SHUFFLE = {
            "......#.",
            "##..####",
            "..#.#.#.",
            "...#....",
            "...#....",
            "..#.#.#.",
            "##..####",
            "......#.",
    };
    static final String[] REPEAT = {
            "..#.....",
            ".######.",
            "..#....#",
            "#......#",
            "#......#",
            "#....#..",
            ".######.",
            ".....#..",
    };
    /** The three bars of the Spotify mark, drawn dark on a green dot of 9 x 9 pixels. */
    static final String[] LOGO_BARS = {
            ".........",
            ".........",
            "..#####..",
            ".#.....#.",
            "..####...",
            "..#...#..",
            "...###...",
            ".........",
            ".........",
    };

    private Draw() {
    }

    /** Spotify mark: green dot with the three bars. */
    static void logo(HudGraphics g, int x, int y, int alpha) {
        int green = (alpha << 24) | 0x1ED760;
        g.roundedRect(x, y, 9, 9, 4, green);
        icon(g, LOGO_BARS, x, y, 1, (alpha << 24) | 0x0E0E0E);
    }

    /** Filled circle of diameter {@code d} with its top left corner at (x, y). */
    static void circle(HudGraphics g, int x, int y, int d, int color) {
        if (d > 0) {
            g.roundedRect(x, y, d, d, d / 2, color);
        }
    }

    /** One pixel wide outline of a rounded rectangle (nothing inside, so it also works on see-through fills). */
    static void ring(HudGraphics g, int x, int y, int w, int h, int radius, int color) {
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        if (w <= 0 || h <= 0) {
            return;
        }
        g.fill(x + r, y, x + w - r, y + 1, color);
        g.fill(x + r, y + h - 1, x + w - r, y + h, color);
        g.fill(x, y + r, x + 1, y + h - r, color);
        g.fill(x + w - 1, y + r, x + w, y + h - r, color);
        // corner rows: each one from its own edge to the edge of the row above (row 0: to the straight top line),
        // so the arc has no gaps; same insets as HudGraphics.roundedRect
        int above = r;
        for (int i = 0; i < r; i++) {
            int d = r - i;
            int inset = (int) Math.ceil(r - Math.sqrt(r * r - d * d));
            int to = Math.max(inset + 1, above);
            g.fill(x + inset, y + i, x + to, y + i + 1, color);
            g.fill(x + w - to, y + i, x + w - inset, y + i + 1, color);
            g.fill(x + inset, y + h - i - 1, x + to, y + h - i, color);
            g.fill(x + w - to, y + h - i - 1, x + w - inset, y + h - i, color);
            above = inset;
        }
    }

    /** Mixes two ARGB colours (t = 0: a, t = 1: b). */
    static int mix(int a, int b, float t) {
        float k = Math.max(0f, Math.min(1f, t));
        int aa = a >>> 24, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int ba = b >>> 24, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return Math.round(aa + (ba - aa) * k) << 24 | Math.round(ar + (br - ar) * k) << 16
                | Math.round(ag + (bg - ag) * k) << 8 | Math.round(ab + (bb - ab) * k);
    }

    /** The colour with its alpha multiplied by {@code factor}. */
    static int fade(int argb, float factor) {
        int a = Math.round((argb >>> 24) * Math.max(0f, Math.min(1f, factor)));
        return a << 24 | (argb & 0xFFFFFF);
    }

    static String[] mirror(String[] icon) {
        String[] out = new String[icon.length];
        for (int i = 0; i < icon.length; i++) {
            out[i] = new StringBuilder(icon[i]).reverse().toString();
        }
        return out;
    }

    /** Draws a pixel icon ('#' = set) with {@code scale} GUI pixels per icon pixel; runs become one fill each. */
    static void icon(HudGraphics g, String[] icon, int x, int y, int scale, int color) {
        for (int row = 0; row < icon.length; row++) {
            String line = icon[row];
            int col = 0;
            while (col < line.length()) {
                if (line.charAt(col) != '#') {
                    col++;
                    continue;
                }
                int start = col;
                while (col < line.length() && line.charAt(col) == '#') {
                    col++;
                }
                g.fill(x + start * scale, y + row * scale, x + col * scale, y + (row + 1) * scale, color);
            }
        }
    }

    /** The cover, one GUI pixel per cell (cells with alpha below 255 blend, e.g. rounded corners). */
    static void cover(HudGraphics g, Cover cover, int x, int y) {
        for (int row = 0; row < cover.size(); row++) {
            int[] runs = cover.row(row);
            for (int i = 0; i < runs.length; i += 3) {
                if ((runs[i + 2] >>> 24) != 0) {
                    g.fill(x + runs[i], y + row, x + runs[i] + runs[i + 1], y + row + 1, runs[i + 2]);
                }
            }
        }
    }

    /** Dark square with a note while no cover is known. */
    static void emptyCover(HudGraphics g, int x, int y, int size, int color) {
        g.fill(x, y, x + size, y + size, 0xFF282828);
        int scale = Math.max(1, size / 17);
        int w = NOTE[0].length() * scale;
        int h = NOTE.length * scale;
        icon(g, NOTE, x + (size - w) / 2, y + (size - h) / 2, scale, color);
    }

    /**
     * Horizontal offset of a text that is wider than its box: it waits, runs to its end, waits and starts again.
     */
    static int scroll(int textWidth, int boxWidth, long now) {
        int overflow = textWidth - boxWidth;
        if (overflow <= 0) {
            return 0;
        }
        long pause = 1800;
        long run = overflow * 1000L / 25; // 25 GUI pixels per second
        long t = Math.floorMod(now, pause + run + pause);
        if (t < pause) {
            return 0;
        }
        if (t < pause + run) {
            return (int) ((t - pause) * overflow / run);
        }
        return overflow;
    }

    /** Text cut to {@code maxWidth} with "..." at the end. */
    static String shorten(HudGraphics g, String text, int maxWidth) {
        if (g.textWidth(text) <= maxWidth) {
            return text;
        }
        String dots = "...";
        int end = text.length();
        while (end > 0 && g.textWidth(text.substring(0, end) + dots) > maxWidth) {
            end--;
        }
        return text.substring(0, end).stripTrailing() + dots;
    }

    /** One line of text inside a box: running (if {@code scroll}) or cut, clipped to the box. */
    static void line(HudGraphics g, String text, int x, int y, int width, int color, boolean scroll, boolean right,
                     long now) {
        int tw = g.textWidth(text);
        if (tw <= width) {
            g.text(text, right ? x + width - tw : x, y, color, false);
            return;
        }
        if (!scroll) {
            g.text(shorten(g, text, width), x, y, color, false);
            return;
        }
        g.enableScissor(x, y - 1, x + width, y + g.lineHeight() + 1);
        g.text(text, x - scroll(tw, width, now), y, color, false);
        g.disableScissor();
    }

    /** Text at half size (the times under the progress bar). */
    static void small(HudGraphics g, String text, int x, int y, int color) {
        g.push();
        g.translate(x, y);
        g.scale(0.5f);
        g.text(text, 0, 0, color, false);
        g.pop();
    }

    static int smallWidth(HudGraphics g, String text) {
        return (g.textWidth(text) + 1) / 2;
    }
}
