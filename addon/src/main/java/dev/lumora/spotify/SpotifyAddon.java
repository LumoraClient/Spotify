package dev.lumora.spotify;

import dev.lumora.api.Registration;
import dev.lumora.api.addon.AddonContext;
import dev.lumora.api.addon.LumoraAddon;
import dev.lumora.api.config.BooleanSetting;
import dev.lumora.api.config.ChoiceSetting;
import dev.lumora.api.config.SettingsGroup;
import dev.lumora.api.event.client.ClientStoppingEvent;
import dev.lumora.api.input.Keys;
import dev.lumora.api.render.DynamicTextures;
import dev.lumora.api.render.TextureRef;
import dev.lumora.api.task.TaskScheduler;
import dev.lumora.spotify.media.Cover;
import dev.lumora.spotify.media.LinuxMediaSource;
import dev.lumora.spotify.media.MacMediaSource;
import dev.lumora.spotify.media.MediaSource;
import dev.lumora.spotify.media.ProcessRunner;
import dev.lumora.spotify.media.WindowsMediaSource;
import dev.lumora.spotify.widget.CoverTextures;
import dev.lumora.spotify.widget.PlayerWidget;
import dev.lumora.spotify.widget.TrackWidget;

import java.nio.file.Path;
import java.util.concurrent.Executor;

/**
 * Spotify for Lumora: shows the song the local Spotify app plays (cover, title, artist, progress) and controls it
 * (play/pause, next, previous, jump), with two HUD widgets, keybinds and an optional note on every new song.
 */
public final class SpotifyAddon implements LumoraAddon {
    private BooleanSetting enabled;
    private BooleanSetting notifyTrack;
    private ChoiceSetting shareSong;
    private BooleanSetting showOthers;
    private BooleanSetting showInTab;
    private BooleanSetting showInFriends;
    private SpotifyService service;
    private Registration enabledListener;

    @Override
    public void onInitialize(AddonContext context) {
        SettingsGroup s = context.configuration().settings();
        String prefix = s.translationPrefix();
        enabled = s.toggle("enabled", true).section(prefix + "section.general");
        notifyTrack = s.toggle("notify_track", false);
        // the song at the name (Lumora Social, Lumora API 1.13; tab list and friends list since API 1.15)
        shareSong = s.choice("share_song", "all", "all", "friends", "off");
        showOthers = s.toggle("show_others", true);
        showInTab = s.toggle("show_in_tab", true).requires(showOthers);
        showInFriends = s.toggle("show_in_friends", true).requires(showOthers);
    }

    @Override
    public void onEnable(AddonContext context) {
        TaskScheduler tasks = context.tasks();
        Executor clientThread = task -> {
            try {
                tasks.onClientThread(task);
            } catch (IllegalStateException ignored) {
                // the addon was switched off meanwhile
            }
        };
        Executor background = task -> {
            try {
                tasks.runAsync(task);
            } catch (IllegalStateException ignored) {
                // the addon was switched off meanwhile
            }
        };
        Path script = context.configDirectory().resolve("lumora").resolve("addons").resolve("spotify")
                .resolve("windows-media.ps1");
        SpotifyService s = new SpotifyService(() -> switch (MediaSource.Platform.current()) {
            case WINDOWS -> new WindowsMediaSource(script, background, clientThread);
            case MAC -> new MacMediaSource(ProcessRunner.SYSTEM, background, clientThread, Cover::download);
            case LINUX -> new LinuxMediaSource(ProcessRunner.SYSTEM, background, clientThread, Cover::download);
            case OTHER -> null;
        }, background, clientThread, message -> context.logger().info(message));
        service = s;

        boolean[] first = {true};
        s.onTrackChange(state -> {
            // no note for the song that already runs when the game starts
            if (first[0]) {
                first[0] = false;
                return;
            }
            if (notifyTrack.get()) {
                context.notifications().info("Spotify", state.artist().isEmpty() ? state.title()
                        : state.title() + " - " + state.artist());
            }
        });

        context.widgets().register(new PlayerWidget(s, context.game(), () -> context.theme().accent(), textures(context)));
        context.widgets().register(new TrackWidget(s));
        context.keybinds().register("play_pause", "spotify.key.play_pause", Keys.UNBOUND, s::togglePlayback);
        context.keybinds().register("next", "spotify.key.next", Keys.UNBOUND, s::next);
        context.keybinds().register("previous", "spotify.key.previous", Keys.UNBOUND, s::previous);
        context.keybinds().register("shuffle", "spotify.key.shuffle", Keys.UNBOUND, s::toggleShuffle);
        context.keybinds().register("repeat", "spotify.key.repeat", Keys.UNBOUND, s::cycleRepeat);
        tasks.repeat(1, () -> s.tick(System.currentTimeMillis()));
        SongSharing songs = new SongSharing(context.social(), shareSong::get, showOthers::get, showInTab::get,
                showInFriends::get, s::state);
        context.nameTags().register(songs);
        tasks.repeat(20, songs::update);
        context.events().subscribe(ClientStoppingEvent.class, e -> s.stop());

        enabledListener = enabled.onChange(on -> {
            if (on) {
                s.start();
            } else {
                s.stop();
                songs.clear();
            }
        });
        if (enabled.get()) {
            s.start();
        }
    }

    /**
     * Runtime textures for the sharp cover (Lumora API 1.8). An older Lumora has no {@code textures()}: then the cover
     * is drawn as cells, everything else works the same.
     */
    static CoverTextures textures(AddonContext context) {
        DynamicTextures t;
        try {
            t = context.textures();
        } catch (UnsupportedOperationException | LinkageError e) {
            return CoverTextures.NONE;
        }
        if (t == null) {
            return CoverTextures.NONE;
        }
        return new CoverTextures() {
            @Override
            public TextureRef upload(String name, int width, int height, int[] argb) {
                return t.upload(name, width, height, argb);
            }

            @Override
            public void release(String name) {
                t.release(name);
            }
        };
    }

    @Override
    public void onDisable(AddonContext context) {
        Registration r = enabledListener;
        enabledListener = null;
        if (r != null) {
            r.unregister();
        }
        SpotifyService s = service;
        service = null;
        if (s != null) {
            s.stop();
        }
    }
}
