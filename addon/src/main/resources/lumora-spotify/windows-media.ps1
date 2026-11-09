# Lumora Spotify: reads the Spotify session from the Windows media controls (the same data as the volume
# flyout) and prints one JSON line per change to stdout. Commands come line by line on stdin:
# toggle, next, previous, seek <ms>. The script ends when stdin closes (the game stopped).
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$null = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType = WindowsRuntime]
$null = [Windows.Storage.Streams.IRandomAccessStreamWithContentType, Windows.Storage.Streams, ContentType = WindowsRuntime]

# PowerShell cannot call interface-only WinRT objects directly, so the stream goes through reflection
$asStream = [System.IO.WindowsRuntimeStreamExtensions].GetMethod('AsStreamForRead', [Type[]] @([Windows.Storage.Streams.IInputStream]))
$asTask = [System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
    $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and
    $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'
} | Select-Object -First 1

function Await($operation, [Type] $type) {
    $task = $asTask.MakeGenericMethod($type).Invoke($null, @($operation))
    if (-not $task.Wait(3000)) { throw 'timeout' }
    $task.Result
}

function Esc([string] $s) {
    if ($null -eq $s) { return '' }
    $b = New-Object System.Text.StringBuilder
    foreach ($c in $s.ToCharArray()) {
        $code = [int] $c
        if ($c -eq '"') { [void] $b.Append('\"') }
        elseif ($c -eq '\') { [void] $b.Append('\\') }
        elseif ($code -lt 0x20 -or $code -gt 0x7e) { [void] $b.Append(('\u{0:x4}' -f $code)) }
        else { [void] $b.Append($c) }
    }
    $b.ToString()
}

function Cover($properties) {
    if ($null -eq $properties.Thumbnail) { return '' }
    $stream = Await ($properties.Thumbnail.OpenReadAsync()) ([Windows.Storage.Streams.IRandomAccessStreamWithContentType])
    try {
        $net = $asStream.Invoke($null, @($stream))
        $memory = New-Object System.IO.MemoryStream
        $net.CopyTo($memory)
        if ($memory.Length -gt 4MB) { return '' }
        [Convert]::ToBase64String($memory.ToArray())
    } finally {
        if ($null -ne $net) { $net.Dispose() }
    }
}

$manager = Await ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])
$stdin = New-Object System.IO.StreamReader([Console]::OpenStandardInput())
$pending = $stdin.ReadLineAsync()
$last = ''
$lastTrack = ''
$coverTries = 0
$tryTrack = ''
$lastSent = [DateTime]::MinValue

while ($true) {
    $session = $null
    foreach ($s in $manager.GetSessions()) {
        if ($s.SourceAppUserModelId -like '*Spotify*') { $session = $s; break }
    }

    if ($pending.IsCompleted) {
        $command = $pending.Result
        if ($null -eq $command) { break }
        $pending = $stdin.ReadLineAsync()
        if ($null -ne $session) {
            try {
                switch -Regex ($command) {
                    '^toggle$' { $null = Await ($session.TryTogglePlayPauseAsync()) ([bool]) }
                    '^next$' { $null = Await ($session.TrySkipNextAsync()) ([bool]) }
                    '^previous$' { $null = Await ($session.TrySkipPreviousAsync()) ([bool]) }
                    '^seek (\d+)$' { $null = Await ($session.TryChangePlaybackPositionAsync([long] $Matches[1] * 10000)) ([bool]) }
                }
            } catch { }
        }
        continue
    }

    try {
        if ($null -eq $session) {
            $line = '{"connected":false}'
            $lastTrack = ''
        } else {
            $properties = Await ($session.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
            $timeline = $session.GetTimelineProperties()
            $playing = $session.GetPlaybackInfo().PlaybackStatus -eq [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionPlaybackStatus]::Playing
            $track = $properties.Title + [char] 0 + $properties.Artist + [char] 0 + $properties.AlbumTitle
            # only needed while playing (to move the position on); paused, Spotify keeps changing it
            $updated = if ($playing) { $timeline.LastUpdatedTime.ToUnixTimeMilliseconds() } else { 0 }
            $line = '{"connected":true,"title":"' + (Esc $properties.Title) + '","artist":"' + (Esc $properties.Artist) +
                '","album":"' + (Esc $properties.AlbumTitle) + '","playing":' + $playing.ToString().ToLower() +
                ',"position":' + [long] $timeline.Position.TotalMilliseconds + ',"length":' + [long] $timeline.EndTime.TotalMilliseconds +
                ',"updated":' + $updated
            if ($track -ne $lastTrack -and $properties.Title) {
                if ($track -ne $tryTrack) { $tryTrack = $track; $coverTries = 0 }
                $cover = ''
                try { $cover = Cover $properties } catch { }
                $coverTries++
                # Spotify sets the cover a moment after the title: ask again a few times
                if ($cover -or $coverTries -ge 8) {
                    $lastTrack = $track
                    $coverTries = 0
                }
                if ($cover -or $lastTrack -eq $track) {
                    $line += ',"cover":"' + $cover + '"'
                }
            }
            $line += '}'
        }
    } catch {
        $line = '{"connected":false,"error":"' + (Esc $_.Exception.Message) + '"}'
    }

    $now = [DateTime]::UtcNow
    if ($line -ne $last -or ($now - $lastSent).TotalSeconds -ge 5) {
        [Console]::Out.WriteLine($line)
        [Console]::Out.Flush()
        $last = $line
        $lastSent = $now
    }
    # four times a second while Spotify runs, once a second while it is closed
    Start-Sleep -Milliseconds $(if ($null -eq $session) { 1000 } else { 250 })
}
