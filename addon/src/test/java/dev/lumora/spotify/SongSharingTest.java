package dev.lumora.spotify;

import dev.lumora.api.render.NameTags;
import dev.lumora.api.social.SocialInfo;
import dev.lumora.spotify.media.PlaybackState;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The song under the name: what is shared with which scope, and the line shown for other players. */
class SongSharingTest {
    /** Lumora Social as far as sharing goes: the last shared line and the lines of others. */
    static class FakeSocial implements SocialInfo {
        String text = "unset";
        StatusScope scope;
        final Map<UUID, String> others = new HashMap<>();

        @Override
        public boolean connected() {
            return true;
        }

        @Override
        public Optional<Member> self() {
            return Optional.empty();
        }

        @Override
        public List<Friend> friends() {
            return List.of();
        }

        @Override
        public boolean isFriend(UUID player) {
            return false;
        }

        @Override
        public Optional<Party> party() {
            return Optional.empty();
        }

        @Override
        public void shareStatus(String text, StatusScope scope) {
            this.text = text;
            this.scope = scope;
        }

        @Override
        public Optional<String> sharedStatus(UUID player) {
            return Optional.ofNullable(others.get(player));
        }
    }

    static PlaybackState playing(String title, String artist, boolean playing) {
        return new PlaybackState(true, title, artist, "", playing, 0, 1000, 0, null, PlaybackState.REPEAT_OFF);
    }

    @Test
    void sharesTheRunningSongWithTheChosenScope() {
        FakeSocial social = new FakeSocial();
        AtomicReference<String> share = new AtomicReference<>("all");
        AtomicReference<PlaybackState> state = new AtomicReference<>(playing("Blinding Lights", "The Weeknd", true));
        SongSharing s = new SongSharing(social, share::get, () -> true, state::get);

        s.update();
        assertEquals("Blinding Lights - The Weeknd", social.text);
        assertEquals(SocialInfo.StatusScope.ALL, social.scope);

        share.set("friends");
        s.update();
        assertEquals(SocialInfo.StatusScope.FRIENDS, social.scope);

        share.set("off");
        s.update();
        assertEquals(SocialInfo.StatusScope.NONE, social.scope, "nobody: cleared");

        share.set("all");
        state.set(playing("Blinding Lights", "The Weeknd", false));
        s.update();
        assertEquals("", social.text, "nothing while paused");

        state.set(PlaybackState.DISCONNECTED);
        s.update();
        assertEquals("", social.text, "nothing without Spotify");

        state.set(playing("Intro", "", true));
        s.update();
        assertEquals("Intro", social.text, "only the title without an artist");
        s.clear();
        assertEquals(SocialInfo.StatusScope.NONE, social.scope);
    }

    @Test
    void showsTheSongsOfOthersBelowTheirName() {
        FakeSocial social = new FakeSocial();
        UUID friend = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        social.others.put(friend, "Song - Artist");
        boolean[] show = {true};
        SongSharing s = new SongSharing(social, () -> "all", () -> show[0], () -> PlaybackState.DISCONNECTED);

        NameTags.Lines lines = s.lines(friend).orElseThrow();
        assertEquals("", lines.above());
        assertEquals("§a♪ §7Song - Artist", lines.below());
        assertTrue(s.lines(stranger).isEmpty(), "shares nothing");
        assertTrue(s.icon(friend, NameTags.Place.WORLD).isEmpty());

        show[0] = false;
        assertTrue(s.lines(friend).isEmpty(), "setting off");

        String longSong = "x".repeat(80);
        assertEquals("§a♪ §7" + "x".repeat(SongSharing.SHOWN_MAX - 1) + "…", SongSharing.below(longSong));
    }
}
