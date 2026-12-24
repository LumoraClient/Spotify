package dev.lumora.spotify;

import dev.lumora.api.render.NameTags;
import dev.lumora.api.social.SocialInfo;
import dev.lumora.spotify.media.PlaybackState;

import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * The song at the player's name: shares the own song over Lumora Social (Lumora API 1.13, scope from the setting
 * {@code share_song}) and shows the songs other players share in a line below their name tag, after their name in the
 * tab list and in the friends list (both Lumora API 1.15). On an older Lumora without shared status lines everything
 * here stays off, the rest of the addon works the same.
 */
final class SongSharing implements NameTags.Decorator {
    /** Characters of a song shown under a name; longer ones end with "…". */
    static final int SHOWN_MAX = 48;
    /** The same in the tab list, which grows with its widest entry. */
    static final int TAB_MAX = 24;
    /** The same in the friends list. */
    static final int FRIENDS_MAX = 40;

    private final SocialInfo social;
    private final Supplier<String> share;
    private final BooleanSupplier showOthers;
    private final BooleanSupplier showInTab;
    private final BooleanSupplier showInFriends;
    private final Supplier<PlaybackState> playing;
    private volatile boolean unsupported;

    /**
     * @param share         setting "all", "friends" or "off"
     * @param showOthers    setting: show the songs of other players, off hides them everywhere
     * @param showInTab     setting: also in the tab list
     * @param showInFriends setting: also in the friends list
     * @param playing       the current playback state
     */
    SongSharing(SocialInfo social, Supplier<String> share, BooleanSupplier showOthers, BooleanSupplier showInTab,
                BooleanSupplier showInFriends, Supplier<PlaybackState> playing) {
        this.social = social;
        this.share = share;
        this.showOthers = showOthers;
        this.showInTab = showInTab;
        this.showInFriends = showInFriends;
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
        Optional<String> song = song(player, SHOWN_MAX);
        // no lambda: it would need NameTags.Lines (Lumora API 1.7) even without a song
        return song.isEmpty() ? Optional.empty() : Optional.of(new NameTags.Lines("", song.get()));
    }

    /**
     * Only called since Lumora API 1.15. {@code Place.FRIENDS} does not exist before that, so it must not be named
     * anywhere else in this addon: an older Lumora never gets in here.
     */
    @Override
    public Optional<String> note(UUID player, NameTags.Place place) {
        if (place == NameTags.Place.TAB_LIST) {
            return showInTab.getAsBoolean() ? song(player, TAB_MAX) : Optional.empty();
        }
        if (place == NameTags.Place.FRIENDS) {
            return showInFriends.getAsBoolean() ? song(player, FRIENDS_MAX) : Optional.empty();
        }
        return Optional.empty();
    }

    /** The song {@code player} shares, ready to show with at most {@code max} characters; empty for none. */
    private Optional<String> song(UUID player, int max) {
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
        return song.filter(t -> !t.isBlank()).map(t -> shown(t, max));
    }

    /** "Title - Artist" (only the title without an artist). */
    static String line(String title, String artist) {
        String t = title.strip();
        String a = artist == null ? "" : artist.strip();
        return a.isEmpty() ? t : t + " - " + a;
    }

    /** The text at a name: a green note and the song, shortened to {@code max} characters. */
    static String shown(String song, int max) {
        String t = song.strip();
        if (t.codePointCount(0, t.length()) > max) {
            t = t.substring(0, t.offsetByCodePoints(0, max - 1)).strip() + "…";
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
