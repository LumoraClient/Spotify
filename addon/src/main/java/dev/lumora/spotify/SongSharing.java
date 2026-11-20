package dev.lumora.spotify;

import dev.lumora.api.render.NameTags;
import dev.lumora.api.social.SocialInfo;
import dev.lumora.spotify.media.PlaybackState;

import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * The song under the player's name: shares the own song over Lumora Social (Lumora API 1.13, scope from the setting
 * "Song teilen mit") and shows the songs other players share in a line below their name tag. On an older Lumora without
 * shared status lines everything here stays off, the rest of the addon works the same.
 */
final class SongSharing implements NameTags.Decorator {
    /** Characters of a song shown under a name; longer ones end with "…". */
    static final int SHOWN_MAX = 48;

    private final SocialInfo social;
    private final Supplier<String> share;
    private final BooleanSupplier showOthers;
    private final Supplier<PlaybackState> playing;
    private volatile boolean unsupported;

    /**
     * @param share      setting "all", "friends" or "off"
     * @param showOthers setting: show the songs of other players
     * @param playing    the current playback state
     */
    SongSharing(SocialInfo social, Supplier<String> share, BooleanSupplier showOthers, Supplier<PlaybackState> playing) {
        this.social = social;
        this.share = share;
        this.showOthers = showOthers;
        this.playing = playing;
    }

    /** Client thread, every second: the own line for the running song, nothing while paused or not connected. */
    void update() {
        if (unsupported) {
            return;
        }
        PlaybackState s = playing.get();
        String text = s != null && s.connected() && s.playing() && !s.title().isBlank() ? line(s.title(), s.artist()) : "";
        try {
            social.shareStatus(text, scope(share.get()));
        } catch (LinkageError | UnsupportedOperationException e) {
            unsupported = true; // Lumora before API 1.13
        }
    }

    /** Stops sharing (the addon's "connect to Spotify" was switched off). */
    void clear() {
        if (!unsupported) {
            try {
                social.shareStatus("", SocialInfo.StatusScope.NONE);
            } catch (LinkageError | UnsupportedOperationException e) {
                unsupported = true;
            }
        }
    }

    @Override
    public Optional<NameTags.Icon> icon(UUID player, NameTags.Place place) {
        return Optional.empty();
    }

    @Override
    public Optional<NameTags.Lines> lines(UUID player) {
        if (unsupported || !showOthers.getAsBoolean()) {
            return Optional.empty();
        }
        Optional<String> song;
        try {
            song = social.sharedStatus(player);
        } catch (LinkageError | UnsupportedOperationException e) {
            unsupported = true;
            return Optional.empty();
        }
        return song.filter(t -> !t.isBlank()).map(t -> new NameTags.Lines("", below(t)));
    }

    /** "Title - Artist" (only the title without an artist). */
    static String line(String title, String artist) {
        String t = title.strip();
        String a = artist == null ? "" : artist.strip();
        return a.isEmpty() ? t : t + " - " + a;
    }

    /** The line under the name: a green note and the song, shortened. */
    static String below(String song) {
        String t = song.strip();
        if (t.codePointCount(0, t.length()) > SHOWN_MAX) {
            t = t.substring(0, t.offsetByCodePoints(0, SHOWN_MAX - 1)).strip() + "…";
        }
        return "§a♪ §7" + t;
    }

    static SocialInfo.StatusScope scope(String setting) {
        return switch (setting == null ? "" : setting) {
            case "all" -> SocialInfo.StatusScope.ALL;
            case "friends" -> SocialInfo.StatusScope.FRIENDS;
            default -> SocialInfo.StatusScope.NONE;
        };
    }
}
