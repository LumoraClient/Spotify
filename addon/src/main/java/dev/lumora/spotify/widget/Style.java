package dev.lumora.spotify.widget;

/** Layouts of the Spotify player; the id is what the setting stores. */
enum Style {
    /** The look of LumoraSpotify 1.0: cover at the side, controls while the chat is open. */
    CLASSIC("classic", 34, 140, 320),
    /** Rounded card: cover, title, artist, album, controls, Spotify mark, progress bar with times. */
    MODERN("modern", 44, 180, 320),
    /** Compact pill; the cover turns over when the song changes. */
    ISLAND("island", 30, 150, 320),
    /** Like Modern on frosted glass. */
    GLASS("glass", 44, 180, 320),
    /** Like Modern with bars that move with the music. */
    VISUALIZER("visualizer", 44, 250, 320),
    /** Small: cover, title, artist, play and next. */
    MINIMAL("minimal", 24, 130, 220),
    /** Like Modern with a record next to the cover that spins while music plays. */
    VINYL("vinyl", 44, 230, 320),
    /** Extra small: cover, title and the Spotify mark. */
    MICRO("micro", 16, 90, 170);

    final String id;
    /** Height of the content (without glow). */
    final int height;
    final int minWidth;
    final int maxWidth;

    Style(String id, int height, int minWidth, int maxWidth) {
        this.id = id;
        this.height = height;
        this.minWidth = minWidth;
        this.maxWidth = maxWidth;
    }

    static String[] ids() {
        Style[] all = values();
        String[] out = new String[all.length];
        for (int i = 0; i < all.length; i++) {
            out[i] = all[i].id;
        }
        return out;
    }

    static Style of(String id) {
        for (Style s : values()) {
            if (s.id.equals(id)) {
                return s;
            }
        }
        return MODERN;
    }

    /** Big card layouts that share the Modern arrangement. */
    boolean card() {
        return this == MODERN || this == GLASS || this == VISUALIZER || this == VINYL;
    }
}
