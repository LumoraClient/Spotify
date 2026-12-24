package dev.lumora.spotify;

import dev.lumora.api.addon.AddonConfiguration;
import dev.lumora.api.addon.AddonContext;
import dev.lumora.api.config.OptionSetting;
import dev.lumora.api.config.Setting;
import dev.lumora.api.config.SettingsGroup;
import dev.lumora.api.hud.HudWidget;
import dev.lumora.spotify.widget.PlayerWidget;
import dev.lumora.spotify.widget.TrackWidget;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The addon's own settings (order, defaults, stored values) and the texts of every setting in both languages. */
class SettingsTest {
    private static final List<String> LANGUAGES = List.of("de_de.json", "en_us.json");

    /** The settings the addon defines at the start of the game. */
    private static SettingsGroup addonSettings() {
        SettingsGroup group = new SettingsGroup("spotify.setting.");
        AddonConfiguration configuration = new AddonConfiguration() {
            @Override
            public SettingsGroup settings() {
                return group;
            }

            @Override
            public void save() {
            }
        };
        AddonContext context = (AddonContext) Proxy.newProxyInstance(SettingsTest.class.getClassLoader(),
                new Class<?>[]{AddonContext.class}, (proxy, method, args) -> {
                    if (method.getName().equals("configuration")) {
                        return configuration;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        new SpotifyAddon().onInitialize(context);
        return group;
    }

    private static Setting<?> setting(SettingsGroup group, String key) {
        return group.get(key).orElseThrow();
    }

    private static void hasText(Map<String, String> texts, String file, String key) {
        assertFalse(texts.getOrDefault(key, "").isBlank(), file + " misses " + key);
    }

    @Test
    void theSongSettingsStandTogetherUnderGeneral() {
        List<Setting<?>> all = addonSettings().all();
        assertEquals(List.of("enabled", "notify_track", "share_song", "show_others", "show_in_tab", "show_in_friends"),
                all.stream().map(Setting::key).toList());
        assertEquals("spotify.setting.section.general", all.get(0).sectionKey());
        assertTrue(all.stream().skip(1).allMatch(s -> s.sectionKey() == null), "one section for all of them");
    }

    @Test
    void thePlacesAreOnAtFirstAndOnlyShownWhileSongsOfOthersAreOn() {
        SettingsGroup group = addonSettings();
        for (String key : List.of("show_in_tab", "show_in_friends")) {
            assertEquals("true", setting(group, key).encode(), key);
            assertTrue(setting(group, key).isVisible(), key);
        }
        setting(group, "show_others").decode("false");
        for (String key : List.of("show_in_tab", "show_in_friends")) {
            assertFalse(setting(group, key).isVisible(), key);
        }
    }

    @Test
    void valuesStoredByVersion12StayValid() {
        SettingsGroup group = addonSettings();
        Map<String, String> stored = Map.of("enabled", "false", "notify_track", "true", "share_song", "friends",
                "show_others", "false");
        stored.forEach((key, value) -> assertTrue(setting(group, key).decode(value), key));
        stored.forEach((key, value) -> assertEquals(value, setting(group, key).encode(), key));
    }

    @Test
    void everySettingHasAGermanAndEnglishText() throws Exception {
        SettingsGroup addon = addonSettings();
        List<Setting<?>> all = new ArrayList<>(addon.all());
        SpotifyService service = new SpotifyService(Fakes.Source::new, Runnable::run, Runnable::run, m -> { });
        for (HudWidget w : List.of(new PlayerWidget(service, new Fakes.Game()), new TrackWidget(service))) {
            SettingsGroup group = new SettingsGroup("spotify.widget." + w.id() + ".");
            w.configure(group);
            all.addAll(group.all());
        }
        for (String file : LANGUAGES) {
            Map<String, String> texts = Fakes.lang(file);
            for (Setting<?> s : all) {
                hasText(texts, file, s.nameKey());
                if (s instanceof OptionSetting options) {
                    for (String id : options.optionIds()) {
                        hasText(texts, file, options.optionKey(id));
                    }
                }
            }
            for (Setting<?> s : addon.all()) {
                hasText(texts, file, s.descriptionKey());
            }
        }
        assertEquals(Fakes.lang(LANGUAGES.get(0)).keySet(), Fakes.lang(LANGUAGES.get(1)).keySet(),
                "both languages have the same texts");
    }
}
