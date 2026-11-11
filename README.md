# Spotify für Lumora

Lumora-Addon, das den Song der **Spotify-App auf deinem PC** im HUD zeigt: Cover, Titel, Künstler und Fortschritt.
Bei offenem Chat kannst du die Wiedergabe steuern (vorheriger Song, Pause/Weiter, nächster Song, Klick auf den
Balken springt an die Stelle).

Eine JAR läuft in allen Lumora-Versionen (Minecraft 1.8.9 bis 26.3), denn das Addon nutzt nur die öffentliche
Lumora API (ab 1.5.0, Lumora-Client ab 0.3.31) und keine Minecraft-Klassen.

## Neu in 1.0.1

- **Lumora-Akzentfarbe:** Der Fortschrittsbalken kann deine Akzentfarbe aus dem Lumora-Hub (Themes) übernehmen –
  Widget-Einstellungen → Farben → **Lumora-Akzentfarbe**. Ab Werk bleibt er Spotify-Grün.
- Gebaut gegen die Lumora API 1.5.0.

## Funktionen

- **HUD-Widget „Spotify“**: Cover (links oder rechts), Titel und Künstler. Lange Titel laufen durch.
  - Im Spiel ist es verkleinert: nur der Song und ein dünner Fortschrittsbalken.
  - Bei offenem Chat wird es groß: Steuerung, Zeiten und Balken erscheinen.
  - Breite, Hintergrund, Ecken und Farben sind einstellbar, der Balken auch als Regenbogen oder in deiner
    Lumora-Akzentfarbe.
- **HUD-Widget „Spotify-Song (Text)“**: Titel und Künstler als Text, solange Spotify spielt.
- **Tastenbelegungen** für Wiedergabe/Pause, nächsten und vorherigen Song. Ab Werk sind sie nicht belegt.
- **Hinweis bei neuem Song** (optional): ein kurzer Hinweis mit Titel und Künstler.
- Ein- und ausschaltbar über die Einstellung **Mit Spotify verbinden**.

## So kommt das Addon an die Daten

Kein Login, keine Spotify-Web-API, kein Lesen des Spotify-Prozessspeichers. Genutzt wird nur, was das
Betriebssystem für Mediaplayer anbietet:

| System | Quelle |
|---|---|
| Windows 10/11 | Windows-Mediensteuerung (`GlobalSystemMediaTransportControlsSessionManager`, dieselben Daten wie im Lautstärke-Popup). Ein verstecktes PowerShell-Skript (`windows-media.ps1`, im Addon enthalten) liest sie und nimmt die Steuerbefehle an. Es beendet sich, sobald das Spiel geschlossen wird. |
| macOS | AppleScript-Schnittstelle der Spotify-App (`osascript`). Das Skript prüft zuerst, ob Spotify läuft, und startet die App nie selbst. |
| Linux | MPRIS über D-Bus (`dbus-send`), die Standardschnittstelle für Mediaplayer. |

Unter Windows kommt das Cover direkt aus der Mediensteuerung. Unter macOS und Linux lädt das Addon das Bild von der
Adresse, die Spotify selbst angibt (nur `https`). Weil die Lumora API Texturen nur aus Ressourcenpaketen zeichnet,
wird das Cover auf 34 × 34 Punkte verkleinert und als Raster gezeichnet.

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

- **Songs teilen** (Song unter dem Namen anderer Spieler, Menüpunkt „Song in Spotify öffnen“) fehlt. Es läuft
  bei LabyMod über LabyConnect, und Lumora hat keinen entsprechenden Dienst.
- Spotifys Web-Schnittstelle wird nicht genutzt. LabyMod holt dafür einen Schlüssel von laby.net; dieses Addon kommt
  ohne aus, weil die Titeldaten und das Cover vom Betriebssystem kommen.
- Neu sind die Tastenbelegungen, der Sprung per Klick auf den Balken, durchlaufende Titel, der Hinweis bei neuem Song
  und mehr Einstellungen für das Aussehen.

## Aufbau

| Ordner | Inhalt |
|---|---|
| `addon/src/main/java/dev/lumora/spotify/media` | Datenquellen je System, Song-Zustand, Cover |
| `addon/src/main/java/dev/lumora/spotify/widget` | Die beiden HUD-Widgets |
| `addon/src/main/resources/lumora-spotify/windows-media.ps1` | Hilfsskript für Windows |
| `lumora-api/` | Öffentliche Lumora API 1.5.0 (nur zum Bauen, der Client bringt sie mit; das Addon braucht davon 1.5) |

## Lizenz

GNU General Public License v3.0, siehe [LICENSE](LICENSE).
