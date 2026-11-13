package dev.lumora.spotify.widget;

import dev.lumora.api.render.HudGraphics;
import dev.lumora.api.render.TextureRef;
import dev.lumora.spotify.media.Artwork;

/**
 * Draws the cover: as a texture where Lumora can make one (sharp at any size), else as cells. Remembers the
 * previous cover for the flip when the song changes (two texture slots, so both exist during the flip).
 */
final class CoverPainter {
    /** Length of the flip: the old cover turns away, then the new one turns in. */
    static final long FLIP_MILLIS = 420;

    private final CoverTextures textures;
    private final TextureRef[] slots = new TextureRef[2];
    private final long[] slotArtwork = {-1, -1};
    private final int[] slotRadius = {-1, -1};
    private boolean texturesWork = true;
    private Artwork current;
    private Artwork previous;
    private long changedAt = Long.MIN_VALUE / 2;

    CoverPainter(CoverTextures textures) {
        this.textures = textures;
    }

    /** Tells the painter which cover is current; a new one starts the flip. */
    void update(Artwork artwork, long now) {
        if (artwork == current) {
            return;
        }
        previous = current;
        current = artwork;
        changedAt = now;
    }

    /**
     * Draws the current cover into the square (x, y, size); with {@code flip} a change of cover turns it over.
     * {@code empty} draws the placeholder while no cover is known.
     */
    void draw(HudGraphics g, int x, int y, int size, int radius, boolean flip, long now, Runnable empty) {
        long t = now - changedAt;
        if (!flip || t >= FLIP_MILLIS || t < 0) {
            plain(g, current, x, y, size, radius, empty);
            return;
        }
        float half = FLIP_MILLIS / 2f;
        boolean first = t < half;
        float sx = Math.max(0.02f, first ? 1f - t / half : (t - half) / half);
        float cx = x + size / 2f;
        g.push();
        g.translate(cx, 0);
        g.scale(sx, 1f);
        g.translate(-cx, 0);
        plain(g, first ? previous : current, x, y, size, radius, empty);
        g.pop();
    }

    private void plain(HudGraphics g, Artwork art, int x, int y, int size, int radius, Runnable empty) {
        if (art == null) {
            empty.run();
            return;
        }
        TextureRef tex = texture(art, size > 0 ? radius * Artwork.SIZE / size : 0);
        if (tex != null) {
            g.texture(tex, x, y, size, size, Artwork.SIZE, Artwork.SIZE);
        } else {
            Draw.cover(g, art.grid(size, radius), x, y);
        }
    }

    /** The texture of this cover with these corners, uploaded if needed; {@code null} where textures fail. */
    private TextureRef texture(Artwork art, int radius) {
        if (!texturesWork) {
            return null;
        }
        for (int i = 0; i < 2; i++) {
            if (slotArtwork[i] == art.id() && slotRadius[i] == radius && slots[i] != null) {
                return slots[i];
            }
        }
        // use the slot this cover already had, else the one that holds neither the current nor the previous cover
        int slot = -1;
        for (int i = 0; i < 2 && slot < 0; i++) {
            if (slotArtwork[i] == art.id()) {
                slot = i;
            }
        }
        for (int i = 0; i < 2 && slot < 0; i++) {
            long held = slotArtwork[i];
            boolean needed = current != null && held == current.id() || previous != null && held == previous.id();
            if (!needed) {
                slot = i;
            }
        }
        if (slot < 0) {
            slot = 0;
        }
        TextureRef ref;
        try {
            ref = textures.upload("cover-" + slot, Artwork.SIZE, Artwork.SIZE, art.rounded(radius));
        } catch (RuntimeException | LinkageError e) {
            ref = null;
        }
        if (ref == null) {
            texturesWork = false;
            return null;
        }
        slots[slot] = ref;
        slotArtwork[slot] = art.id();
        slotRadius[slot] = radius;
        return ref;
    }

    /** Whether covers are drawn as textures (false: as cells). */
    boolean sharp() {
        return texturesWork && textures != CoverTextures.NONE;
    }
}
