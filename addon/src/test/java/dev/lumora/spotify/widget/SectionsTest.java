package dev.lumora.spotify.widget;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.lumora.api.config.Setting;
import dev.lumora.api.config.SettingsGroup;
import dev.lumora.api.hud.HudWidget;
import dev.lumora.spotify.Fakes;
import dev.lumora.spotify.SpotifyService;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The widget settings are sorted into sections, and every section heading has a German and an English text. */
class SectionsTest {
    private final SpotifyService service = new SpotifyService(Fakes.Source::new, Runnable::run, Runnable::run, m -> { });
    private final Fakes.Game game = new Fakes.Game();

    private static SettingsGroup settings(HudWidget widget) {
        SettingsGroup settings = new SettingsGroup("spotify.widget." + widget.id() + ".");
        widget.configure(settings);
        return settings;
    }

    /** Section of every setting in the order of the settings card. */
    private static Map<String, String> sections(SettingsGroup group) {
        Map<String, String> out = new LinkedHashMap<>();
        String current = null;
        for (Setting<?> s : group.all()) {
            if (s.sectionKey() != null) {
                current = s.sectionKey();
            }
            out.put(s.key(), current);
        }
        return out;
    }

    private static Map<String, String> lang(String file) throws Exception {
        try (InputStream in = SectionsTest.class.getResourceAsStream("/assets/spotify/lang/" + file)) {
            assertNotNull(in, file);
            return new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8),
                    new TypeToken<Map<String, String>>() { }.getType());
        }
    }

    private static void in(Map<String, String> sections, String section, List<String> keys) {
        for (String key : keys) {
            assertEquals(section, sections.get(key), key);
        }
    }

    @Test
    void playerSettingsAreSortedByTopic() {
        Map<String, String> s = sections(settings(new PlayerWidget(service, game)));
        String p = "spotify.widget.player.section.";
        in(s, p + "layout", List.of("style", "width", "show_cover", "cover_side", "show_logo"));
        in(s, p + "info", List.of("show_title", "show_artist", "show_album", "show_times", "show_progress"));
        in(s, p + "controls", List.of("show_play", "show_skip", "show_shuffle", "show_repeat"));
        in(s, p + "colors", List.of("accent_mode", "progress", "accent_border", "title_color", "artist_color"));
        in(s, p + "background", List.of("glass", "background", "opacity", "corners"));
        in(s, p + "effects", List.of("visualizer", "cover_flip", "vinyl_spin", "glow", "glow_strength", "animations"));
        in(s, p + "behavior", List.of("minimize", "scroll"));
    }

    @Test
    void trackSettingsHaveSections() {
        Map<String, String> s = sections(settings(new TrackWidget(service)));
        in(s, "spotify.widget.track.section.look", List.of("labels", "background"));
        in(s, "spotify.widget.track.section.colors", List.of("label_color", "value_color"));
    }

    @Test
    void everySectionHasAGermanAndEnglishHeading() throws Exception {
        List<String> keys = new java.util.ArrayList<>(List.of("spotify.setting.section.general"));
        for (HudWidget w : List.of(new PlayerWidget(service, game), new TrackWidget(service))) {
            for (String key : sections(settings(w)).values()) {
                assertNotNull(key, w.id() + ": every setting is in a section");
                if (!keys.contains(key)) {
                    keys.add(key);
                }
            }
        }
        for (String file : List.of("de_de.json", "en_us.json")) {
            Map<String, String> texts = lang(file);
            for (String key : keys) {
                assertTrue(texts.containsKey(key), file + " misses " + key);
            }
        }
    }
}
