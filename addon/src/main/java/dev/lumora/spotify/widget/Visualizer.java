package dev.lumora.spotify.widget;

import dev.lumora.api.render.HudGraphics;

/**
 * Bars that move with the music. With a measured loudness (Windows) their height follows Spotify's real level; each
 * bar adds its own smooth wobble so they do not all move alike. Without a measurement they move on their own while
 * music plays and settle while it is paused.
 */
final class Visualizer {
    static final int BAR = 2;
    static final int GAP = 1;

    private Visualizer() {
    }

    /** Height factors 0..1 of {@code count} bars at {@code now}. {@code level} below 0: no measurement. */
    static float[] heights(int count, float level, boolean playing, boolean animate, long now) {
        float[] out = new float[Math.max(0, count)];
        float base;
        if (level >= 0) {
            base = Math.min(1f, 0.15f + level * 1.1f);
        } else if (playing) {
            base = animate ? 0.55f + 0.2f * (float) Math.sin(now / 900.0) : 0.6f;
        } else {
            base = 0.08f;
        }
        double t = animate ? now : 0;
        for (int i = 0; i < out.length; i++) {
            double wobble = 0.5 + 0.5 * Math.sin(t * 0.0042 * (1 + 0.37 * (i % 5)) + i * 1.7)
                    * Math.cos(t * 0.0023 * (1 + 0.21 * (i % 7)) + i * 0.6);
            double envelope = 0.55 + 0.45 * Math.sin(Math.PI * (i + 0.5) / out.length);
            out[i] = (float) Math.max(0.06, Math.min(1.0, base * envelope * (0.35 + 0.65 * wobble)));
        }
        return out;
    }

    /** Draws mirrored bars into (x, y, width, height), centred on the middle line. */
    static void draw(HudGraphics g, int x, int y, int width, int height, float[] heights, int color) {
        int step = BAR + GAP;
        int mid = y + height / 2;
        for (int i = 0; i < heights.length; i++) {
            int bx = x + i * step;
            if (bx + BAR > x + width) {
                break;
            }
            int h = Math.max(1, Math.round(height * heights[i]));
            int top = mid - h / 2;
            g.fill(bx, top, bx + BAR, top + h, Draw.fade(color, 0.55f + 0.45f * heights[i]));
        }
    }

    static int count(int width) {
        return Math.max(0, (width + GAP) / (BAR + GAP));
    }
}
