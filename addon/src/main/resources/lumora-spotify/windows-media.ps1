# Lumora Spotify: reads the Spotify session from the Windows media controls (the same data as the volume
# flyout) and prints one JSON line per change to stdout. Commands come line by line on stdin:
# toggle, next, previous, seek <ms>, shuffle on|off, repeat none|track|list, meter on|off.
# With the meter on it also prints "L <0..1000>" twenty times a second: the peak level of Spotify's own audio
# session (Windows audio meter, the same value as the volume mixer's bar), for the visualizer.
# Everything stays on this PC: no login, no web API, no reading of the Spotify process.
# The script ends when stdin closes (the game stopped).
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$null = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType = WindowsRuntime]
$null = [Windows.Storage.Streams.IRandomAccessStreamWithContentType, Windows.Storage.Streams, ContentType = WindowsRuntime]
$null = [Windows.Media.MediaPlaybackAutoRepeatMode, Windows.Media, ContentType = WindowsRuntime]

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

# Peak meter of Spotify's audio sessions (Core Audio, read only). C# 5: compiled by Windows PowerShell 5.1.
$meterOk = $false
try {
    Add-Type -TypeDefinition @'
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Runtime.InteropServices;

namespace LumoraSpotify {
    [ComImport, Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IMMDeviceEnumerator {
        int EnumAudioEndpoints(int dataFlow, int stateMask, out IntPtr devices);
        int GetDefaultAudioEndpoint(int dataFlow, int role, out IMMDevice device);
    }

    [ComImport, Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IMMDevice {
        int Activate(ref Guid iid, int clsCtx, IntPtr activationParams, [MarshalAs(UnmanagedType.IUnknown)] out object iface);
    }

    [ComImport, Guid("77AA99A0-1BD6-484F-8BC7-2C654C9A9B6F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IAudioSessionManager2 {
        int GetAudioSessionControl(IntPtr sessionGuid, int flags, out IntPtr control);
        int GetSimpleAudioVolume(IntPtr sessionGuid, int flags, out IntPtr volume);
        int GetSessionEnumerator(out IAudioSessionEnumerator sessions);
    }

    [ComImport, Guid("E2F5BB11-0570-40CA-ACDD-3AA01277DEE8"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IAudioSessionEnumerator {
        int GetCount(out int count);
        int GetSession(int index, out IAudioSessionControl2 session);
    }

    [ComImport, Guid("BFB7FF88-7239-4FC9-8FA2-07C950BE9C6D"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IAudioSessionControl2 {
        int GetState(out int state);
        int GetDisplayName(out IntPtr name);
        int SetDisplayName(IntPtr name, IntPtr context);
        int GetIconPath(out IntPtr path);
        int SetIconPath(IntPtr path, IntPtr context);
        int GetGroupingParam(out Guid param);
        int SetGroupingParam(ref Guid param, IntPtr context);
        int RegisterAudioSessionNotification(IntPtr notification);
        int UnregisterAudioSessionNotification(IntPtr notification);
        int GetSessionIdentifier(out IntPtr id);
        int GetSessionInstanceIdentifier(out IntPtr id);
        int GetProcessId(out uint pid);
    }

    [ComImport, Guid("C02216F6-8C67-4B5B-9D00-D008E73E0064"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IAudioMeterInformation {
        int GetPeakValue(out float peak);
    }

    [ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")]
    class MMDeviceEnumerator {
    }

    public static class Meter {
        static readonly List<IAudioMeterInformation> meters = new List<IAudioMeterInformation>();
        static DateTime refreshed = DateTime.MinValue;

        // highest peak (0..1) of all audio sessions of the process; the session list is looked up every 3 seconds
        public static float Peak(string processName) {
            double age = (DateTime.UtcNow - refreshed).TotalSeconds;
            if (age > 3) {
                Refresh(processName);
            }
            float max = 0;
            foreach (IAudioMeterInformation m in meters) {
                try {
                    float p;
                    if (m.GetPeakValue(out p) == 0 && p > max) {
                        max = p;
                    }
                } catch (Exception) {
                    refreshed = DateTime.MinValue;
                }
            }
            return Math.Min(1f, max);
        }

        static void Refresh(string processName) {
            refreshed = DateTime.UtcNow;
            meters.Clear();
            IMMDeviceEnumerator devices = (IMMDeviceEnumerator) new MMDeviceEnumerator();
            IMMDevice device;
            if (devices.GetDefaultAudioEndpoint(0, 1, out device) != 0 || device == null) {
                return;
            }
            Guid iid = typeof(IAudioSessionManager2).GUID;
            object activated;
            if (device.Activate(ref iid, 23, IntPtr.Zero, out activated) != 0 || activated == null) {
                return;
            }
            IAudioSessionEnumerator sessions;
            if (((IAudioSessionManager2) activated).GetSessionEnumerator(out sessions) != 0 || sessions == null) {
                return;
            }
            int count;
            sessions.GetCount(out count);
            for (int i = 0; i < count; i++) {
                IAudioSessionControl2 control;
                if (sessions.GetSession(i, out control) != 0 || control == null) {
                    continue;
                }
                uint pid;
                control.GetProcessId(out pid);
                string name = "";
                try {
                    name = Process.GetProcessById((int) pid).ProcessName;
                } catch (Exception) {
                }
                if (string.Equals(name, processName, StringComparison.OrdinalIgnoreCase)) {
                    meters.Add((IAudioMeterInformation) control);
                }
            }
        }
    }
}
'@
    $meterOk = $true
} catch { }

function Manager {
    Await ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])
}

$manager = Manager
$managerAt = [DateTime]::UtcNow
$stdin = New-Object System.IO.StreamReader([Console]::OpenStandardInput())
$pending = $stdin.ReadLineAsync()
$last = ''
$lastTrack = ''
$coverTries = 0
$tryTrack = ''
$lastSent = [DateTime]::MinValue
$session = $null
$nextRead = [DateTime]::MinValue
$meterOn = $false

[Console]::Out.WriteLine('{"meter":' + $meterOk.ToString().ToLower() + '}')
[Console]::Out.Flush()

while ($true) {
    if ($pending.IsCompleted) {
        $command = $pending.Result
        if ($null -eq $command) { break }
        $pending = $stdin.ReadLineAsync()
        if ($command -match '^meter (on|off)$') { $meterOn = $Matches[1] -eq 'on'; continue }
        if ($null -ne $session) {
            try {
                switch -Regex ($command) {
                    '^toggle$' { $null = Await ($session.TryTogglePlayPauseAsync()) ([bool]) }
                    '^next$' { $null = Await ($session.TrySkipNextAsync()) ([bool]) }
                    '^previous$' { $null = Await ($session.TrySkipPreviousAsync()) ([bool]) }
                    '^seek (\d+)$' { $null = Await ($session.TryChangePlaybackPositionAsync([long] $Matches[1] * 10000)) ([bool]) }
                    '^shuffle (on|off)$' { $null = Await ($session.TryChangeShuffleActiveAsync($Matches[1] -eq 'on')) ([bool]) }
                    '^repeat (none|track|list)$' {
                        $mode = [Enum]::Parse([Windows.Media.MediaPlaybackAutoRepeatMode], $Matches[1], $true)
                        $null = Await ($session.TryChangeAutoRepeatModeAsync($mode)) ([bool])
                    }
                }
            } catch { }
            $nextRead = [DateTime]::MinValue
        }
        continue
    }

    $now = [DateTime]::UtcNow
    if ($now -ge $nextRead) {
        # a fresh connection to the media controls every 10 minutes, so a stale one cannot freeze the widget
        if (($now - $managerAt).TotalMinutes -ge 10) {
            try { $manager = Manager; $managerAt = $now } catch { }
        }
        $session = $null
        try {
            foreach ($s in $manager.GetSessions()) {
                if ($s.SourceAppUserModelId -like '*Spotify*') { $session = $s; break }
            }
        } catch {
            try { $manager = Manager; $managerAt = $now } catch { }
        }
        try {
            if ($null -eq $session) {
                $line = '{"connected":false}'
                $lastTrack = ''
            } else {
                $properties = Await ($session.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
                $timeline = $session.GetTimelineProperties()
                $info = $session.GetPlaybackInfo()
                $playing = $info.PlaybackStatus -eq [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionPlaybackStatus]::Playing
                $track = $properties.Title + [char] 0 + $properties.Artist + [char] 0 + $properties.AlbumTitle
                # only needed while playing (to move the position on); paused, Spotify keeps changing it
                $updated = if ($playing) { $timeline.LastUpdatedTime.ToUnixTimeMilliseconds() } else { 0 }
                $shuffle = 'null'
                if ($info.Controls.IsShuffleEnabled -and $null -ne $info.IsShuffleActive) { $shuffle = ([bool] $info.IsShuffleActive).ToString().ToLower() }
                $repeat = 'null'
                if ($info.Controls.IsRepeatEnabled -and $null -ne $info.AutoRepeatMode) { $repeat = '"' + $info.AutoRepeatMode.ToString().ToLower() + '"' }
                $line = '{"connected":true,"title":"' + (Esc $properties.Title) + '","artist":"' + (Esc $properties.Artist) +
                    '","album":"' + (Esc $properties.AlbumTitle) + '","playing":' + $playing.ToString().ToLower() +
                    ',"position":' + [long] $timeline.Position.TotalMilliseconds + ',"length":' + [long] $timeline.EndTime.TotalMilliseconds +
                    ',"updated":' + $updated + ',"shuffle":' + $shuffle + ',"repeat":' + $repeat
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

        if ($line -ne $last -or ($now - $lastSent).TotalSeconds -ge 5) {
            [Console]::Out.WriteLine($line)
            [Console]::Out.Flush()
            $last = $line
            $lastSent = $now
        }
        # four times a second while Spotify runs, once a second while it is closed
        $nextRead = $now.AddMilliseconds($(if ($null -eq $session) { 1000 } else { 250 }))
    }

    if ($meterOn -and $meterOk -and $null -ne $session) {
        $peak = 0
        try { $peak = [LumoraSpotify.Meter]::Peak('Spotify') } catch { }
        [Console]::Out.WriteLine('L ' + [int] ($peak * 1000))
        [Console]::Out.Flush()
        Start-Sleep -Milliseconds 50
    } else {
        $wait = [int] ($nextRead - [DateTime]::UtcNow).TotalMilliseconds
        Start-Sleep -Milliseconds ([Math]::Max(20, [Math]::Min(250, $wait)))
    }
}
