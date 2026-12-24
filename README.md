# Spotify für Lumora

Lumora-Addon, das den Song der **Spotify-App auf deinem PC** im HUD zeigt: Cover, Titel, Künstler und Fortschritt.
Bei offenem Chat kannst du die Wiedergabe steuern (vorheriger Song, Pause/Weiter, nächster Song, Klick auf den
Balken springt an die Stelle).

Eine JAR läuft in allen Lumora-Versionen (Minecraft 1.8.9 bis 26.3), denn das Addon nutzt nur die öffentliche
Lumora API (ab 1.5.0, Lumora-Client ab 0.3.31; das scharfe Cover braucht API 1.8, der Song unter dem Namen API 1.13,
der Song in Tab-Liste und Freundesliste API 1.15) und keine Minecraft-Klassen.

## Neu in 1.3.0

- **Song in der Tab-Liste und in der Freundesliste:** Was andere Spieler gerade hören, steht jetzt auch kurz hinter
  ihrem Namen in der Tab-Liste und bei deinen Freunden in der Freundesliste im Spiel. Unter Allgemein: „Songs in der
  Tab-Liste“ und „Songs in der Freundesliste“ (beide ab Werk an); „Songs anderer Spieler anzeigen“ aus blendet alles
  aus. Beides braucht die Lumora API 1.15; auf einem älteren Lumora steht der Song wie bisher nur unter dem Namen.
- **Wer deinen Song sieht:** „Meinen Song teilen“ (bisher „Song unter meinem Namen zeigen“) gilt für alle drei Orte. Alle: jeder Lumora-Spieler mit
  diesem Addon. Nur Freunde: nur deine Freunde in Lumora mit diesem Addon. Niemand: Dein Song wird nicht geteilt. Die
  Beschreibung in den Einstellungen sagt das jetzt genau. Deine Einstellungen bleiben erhalten.

## Neu in 1.2.0

- **Song unter dem Namen:** Andere Lumora-Spieler mit diesem Addon sehen unter deinem Namen, was du gerade hörst
  (grüne Note, Titel und Künstler), und du siehst es bei ihnen. Unter Allgemein: „Song unter meinem Namen zeigen“
  (Alle, Nur Freunde, Niemand; Standard Alle) und „Songs anderer Spieler anzeigen“. Geteilt wird nur, solange ein Song
  läuft. Das läuft über Lumora Social (eigener Server, Lumora API 1.13); auf einem älteren Lumora bleibt die Funktion
  aus, alles andere geht wie bisher. Neue Berechtigungen: `nametags`, `social`.

## Neu in 1.1.1

- **Einstellungen aufgeräumt:** Das Player-Widget hat die Abschnitte Layout (mit Spotify-Logo), Song-Infos (mit
  Fortschrittsbalken), Steuerung, Farben, Hintergrund (Glas, Hintergrund, Deckkraft, Ecken), Effekte und Verhalten.
  „Mit Spotify verbinden“ und „Hinweis bei neuem Song“ stehen zusammen unter Allgemein. Alle Werte bleiben erhalten.

## Neu in 1.1.0

Ein komplett neues Player-Widget – alles ohne Login, alles über die Mediensteuerung deines Systems:

- **Acht Layouts:** Modern (neu ab Werk), Dynamic Island, Glas, Visualizer, Minimal, Vinyl, Micro und Klassisch
  (das Aussehen von 1.0).
- **Alles einzeln schaltbar:** Titel, Künstler, Album, Zeit und Länge, Wiedergabe/Pause, Vorheriger/Nächster,
  Zufallswiedergabe, Wiederholen, Spotify-Logo, Fortschrittsbalken.
- **Zufallswiedergabe und Wiederholen** anzeigen und per Klick oder Taste umschalten (Wiederholen: aus → Liste →
  Song; auf macOS nur an/aus).
- **Album-Farben:** Die Akzentfarbe kommt aus dem Cover und gleitet beim Songwechsel weich zur neuen Farbe. Sie färbt
  Fortschrittsbalken, Visualizer, Rahmen und Glow. Alternativ Spotify-Grün, Lumora-Akzent oder eine eigene Farbe.
- **Visualizer:** Balken, die mit der Musik gehen. Unter Windows folgen sie der echten Lautstärke von Spotify
  (Pegelmesser der Windows-Audiositzung, wie im Lautstärkemixer); sonst bewegen sie sich von selbst.
- **Animationen:** Das Cover dreht sich beim Songwechsel, die Schallplatte (Vinyl) dreht sich, solange Musik läuft.
  Alles lässt sich abschalten.
- **Glas-Hintergrund, Glow** (mit Stärke), **Deckkraft** und **Ecken** einstellbar.
- **Scharfes Cover:** Auf Lumora mit API 1.8 (Lumora-Client ab 0.3.40) wird das Cover als echtes Bild gezeichnet;
  auf älteren Versionen wie bisher als Raster.
- **Hängt nicht mehr:** Antwortet das Hilfsskript 15 Sekunden lang nicht, startet das Addon es neu; das Skript baut
  seine Verbindung zur Mediensteuerung alle 10 Minuten frisch auf.
- Neue Tastenbelegungen für Zufallswiedergabe und Wiederholen.

## Neu in 1.0.1

- **Lumora-Akzentfarbe:** Der Fortschrittsbalken kann deine Akzentfarbe aus dem Lumora-Hub (Themes) übernehmen –
  Widget-Einstellungen → Farben → **Lumora-Akzentfarbe**. Ab Werk bleibt er Spotify-Grün.
- Gebaut gegen die Lumora API 1.5.0.

## Funktionen

- **HUD-Widget „Spotify“** in acht Layouts (siehe oben): Cover, Titel, Künstler, Album, Steuerung, Fortschritt,
  Visualizer. Lange Titel laufen durch. Ab Werk erscheinen die Knöpfe, wenn der Chat offen ist (abschaltbar).
  Breite, Hintergrund, Deckkraft, Ecken, Glas, Glow und Farben sind einstellbar.
- **HUD-Widget „Spotify-Song (Text)“**: Titel und Künstler als Text, solange Spotify spielt.
- **Tastenbelegungen** für Wiedergabe/Pause, nächsten und vorherigen Song, Zufallswiedergabe und Wiederholen. Ab Werk sind sie nicht belegt.
- **Hinweis bei neuem Song** (optional): ein kurzer Hinweis mit Titel und Künstler.
- Ein- und ausschaltbar über die Einstellung **Mit Spotify verbinden**.

## So kommt das Addon an die Daten

Kein Login, keine Spotify-Web-API, kein Lesen des Spotify-Prozessspeichers. Genutzt wird nur, was das
Betriebssystem für Mediaplayer anbietet:

| System | Quelle |
|---|---|
| Windows 10/11 | Windows-Mediensteuerung (`GlobalSystemMediaTransportControlsSessionManager`, dieselben Daten wie im Lautstärke-Popup), auch Zufallswiedergabe und Wiederholen. Ein verstecktes PowerShell-Skript (`windows-media.ps1`, im Addon enthalten) liest sie und nimmt die Steuerbefehle an. Es beendet sich, sobald das Spiel geschlossen wird. |
| macOS | AppleScript-Schnittstelle der Spotify-App (`osascript`), auch `shuffling` und `repeating`. Das Skript prüft zuerst, ob Spotify läuft, und startet die App nie selbst. |
| Linux | MPRIS über D-Bus (`dbus-send`), die Standardschnittstelle für Mediaplayer, auch `Shuffle` und `LoopStatus`, sofern Spotify sie meldet. |

Unter Windows kommt das Cover direkt aus der Mediensteuerung. Unter macOS und Linux lädt das Addon das Bild von der
Adresse, die Spotify selbst angibt (nur `https`). Ab Lumora-API 1.8 wird das Cover als Bild (128 × 128) gezeichnet,
auf älteren Versionen als Raster aus farbigen Punkten.

Der Visualizer liest unter Windows nur den Pegel der Audiositzung von Spotify (Windows Core Audio, derselbe Wert wie
der Balken im Lautstärkemixer), solange er angezeigt wird. Spielt Spotify auf einem anderen Ausgabegerät oder ist
stumm, bewegen sich die Balken von selbst.

## Installation

1. Die JAR aus den [Releases](../../releases) (oder aus `addon/build/libs/`) nach `%APPDATA%\LumoraClient\addons`
   kopieren.
2. Im Spiel den Lumora-Hub öffnen, unter **Allgemein → Addons** auf **Installieren** klicken und das Spiel neu
   starten.
3. Das Widget im **HUD-Editor** einschalten und platzieren. Ab Werk sitzt es oben rechts.

## Bauen

```bash
./gradlew build
```

Benötigt wird ein JDK 21 oder neuer. Die JAR liegt danach unter `addon/build/libs/LumoraSpotify-<version>.jar`.

Die Tests laufen ohne Spotify. Ein zusätzlicher Live-Test liest unter Windows nur, ohne Steuerbefehle, die echte
Spotify-App aus:

```bash
LUMORA_SPOTIFY_LIVE=1 ./gradlew :addon:test --tests '*WindowsLiveTest*'
```

## Unterschiede zum LabyMod-Spotify-Addon

Vorbild war das [Spotify-Addon von LabyMod](https://github.com/labymod-addons/spotify). Dieses Addon ist eine
eigene Umsetzung für die Lumora API; es enthält keinen Code und keine Grafiken von dort.

- **Song unter dem Namen** läuft über Lumora Social statt über LabyConnect (seit 1.2.0). Der Menüpunkt „Song in
  Spotify öffnen“ fehlt, weil das Addon keine Spotify-Links kennt (die Daten kommen vom Betriebssystem).
- Spotifys Web-Schnittstelle wird nicht genutzt. LabyMod holt dafür einen Schlüssel von laby.net; dieses Addon kommt
  ohne aus, weil die Titeldaten und das Cover vom Betriebssystem kommen.
- Neu sind die Tastenbelegungen, der Sprung per Klick auf den Balken, durchlaufende Titel, der Hinweis bei neuem Song
  und mehr Einstellungen für das Aussehen.

## Aufbau

| Ordner | Inhalt |
|---|---|
| `addon/src/main/java/dev/lumora/spotify/media` | Datenquellen je System, Song-Zustand, Cover |
| `addon/src/main/java/dev/lumora/spotify/widget` | Die beiden HUD-Widgets, Layouts, Cover-Zeichner, Visualizer |
| `addon/src/main/resources/lumora-spotify/windows-media.ps1` | Hilfsskript für Windows |
| `lumora-api/` | Öffentliche Lumora API 1.15.0 (nur zum Bauen, der Client bringt sie mit; das Addon braucht davon 1.5, das scharfe Cover 1.8, der Song unter dem Namen 1.13, in Tab-Liste und Freundesliste 1.15) |

## Lizenz

GNU General Public License v3.0, siehe [LICENSE](LICENSE).
