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

/** The song at the name: what is shared with which scope, and the texts shown for other players in all three places. */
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
        SongSharing s = new SongSharing(social, share::get, () -> true, () -> true, () -> true, state::get);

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
        SongSharing s = new SongSharing(social, () -> "all", () -> show[0], () -> true, () -> true,
                () -> PlaybackState.DISCONNECTED);

        NameTags.Lines lines = s.lines(friend).orElseThrow();
        assertEquals("", lines.above());
        assertEquals("§a♪ §7Song - Artist", lines.below());
        assertTrue(s.lines(stranger).isEmpty(), "shares nothing");
        assertTrue(s.icon(friend, NameTags.Place.WORLD).isEmpty());

        show[0] = false;
        assertTrue(s.lines(friend).isEmpty(), "setting off");
    }

    @Test
    void showsTheSongsOfOthersInTheTabListAndTheFriendsList() {
        FakeSocial social = new FakeSocial();
        UUID friend = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        UUID blank = UUID.randomUUID();
        social.others.put(friend, "Song - Artist");
        social.others.put(blank, "  ");
        boolean[] show = {true, true, true};
        SongSharing s = new SongSharing(social, () -> "all", () -> show[0], () -> show[1], () -> show[2],
                () -> PlaybackState.DISCONNECTED);

        assertEquals("§a♪ §7Song - Artist", s.note(friend, NameTags.Place.TAB_LIST).orElseThrow());
        assertEquals("§a♪ §7Song - Artist", s.note(friend, NameTags.Place.FRIENDS).orElseThrow());
        assertTrue(s.note(friend, NameTags.Place.WORLD).isEmpty(), "in the world the line below the name shows it");
        for (NameTags.Place place : NameTags.Place.values()) {
            assertTrue(s.note(stranger, place).isEmpty(), "shares nothing: " + place);
            assertTrue(s.note(blank, place).isEmpty(), "shares a blank line: " + place);
            assertTrue(s.icon(friend, place).isEmpty());
        }

        show[1] = false;
        assertTrue(s.note(friend, NameTags.Place.TAB_LIST).isEmpty(), "tab list off");
        assertTrue(s.note(friend, NameTags.Place.FRIENDS).isPresent());
        show[1] = true;
        show[2] = false;
        assertTrue(s.note(friend, NameTags.Place.TAB_LIST).isPresent());
        assertTrue(s.note(friend, NameTags.Place.FRIENDS).isEmpty(), "friends list off");
        assertTrue(s.lines(friend).isPresent(), "below the name both settings do not matter");

        show[2] = true;
        show[0] = false;
        assertTrue(s.lines(friend).isEmpty());
        assertTrue(s.note(friend, NameTags.Place.TAB_LIST).isEmpty(), "songs of others off hides them everywhere");
        assertTrue(s.note(friend, NameTags.Place.FRIENDS).isEmpty(), "songs of others off hides them everywhere");
    }

    @Test
    void shortensTheSongForEachPlace() {
        FakeSocial social = new FakeSocial();
        UUID friend = UUID.randomUUID();
        SongSharing s = new SongSharing(social, () -> "all", () -> true, () -> true, () -> true,
                () -> PlaybackState.DISCONNECTED);
        // an emoji is two chars (a surrogate pair): it counts as one character and is never cut in half
        for (String c : new String[]{"x", "\uD83C\uDFB5"}) {
            social.others.put(friend, c.repeat(80));
            assertEquals("§a♪ §7" + c.repeat(47) + "…", s.lines(friend).orElseThrow().below());
            assertEquals("§a♪ §7" + c.repeat(23) + "…", s.note(friend, NameTags.Place.TAB_LIST).orElseThrow());
            assertEquals("§a♪ §7" + c.repeat(39) + "…", s.note(friend, NameTags.Place.FRIENDS).orElseThrow());

            social.others.put(friend, c.repeat(24));
            assertEquals("§a♪ §7" + c.repeat(24), s.note(friend, NameTags.Place.TAB_LIST).orElseThrow(), "fits exactly");
        }
        assertEquals("§a♪ §7Song…", SongSharing.shown("Song - Artist", 6), "no space before the dots");
    }

    @Test
    void staysOffWithoutSharedStatusLines() {
        int[] asked = {0};
        FakeSocial old = new FakeSocial() {
            @Override
            public Optional<String> sharedStatus(UUID player) {
                asked[0]++;
                throw new NoSuchMethodError("sharedStatus");
            }
        };
        SongSharing s = new SongSharing(old, () -> "all", () -> true, () -> true, () -> true,
                () -> playing("Song", "Artist", true));
        assertTrue(s.note(UUID.randomUUID(), NameTags.Place.TAB_LIST).isEmpty());
        assertTrue(s.note(UUID.randomUUID(), NameTags.Place.FRIENDS).isEmpty());
        assertTrue(s.lines(UUID.randomUUID()).isEmpty());
        s.update();
        assertEquals(1, asked[0], "not asked again");
        assertEquals("unset", old.text);
    }
}
