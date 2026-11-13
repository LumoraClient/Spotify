package dev.lumora.spotify.widget;

import dev.lumora.api.render.TextureRef;

/**
 * Makes textures from pixels for the sharp cover (Lumora API 1.8, {@code AddonContext.textures()}). On older Lumora
 * versions {@link #NONE} is used and the cover is drawn as a grid of cells.
 */
public interface CoverTextures {
    /** Uploads the picture as {@code name}; {@code null} if it cannot be done. Render thread. */
    TextureRef upload(String name, int width, int height, int[] argb);

    /** Frees the texture {@code name}. */
    void release(String name);

    CoverTextures NONE = new CoverTextures() {
        @Override
        public TextureRef upload(String name, int width, int height, int[] argb) {
            return null;
        }

        @Override
        public void release(String name) {
        }
    };
}
