# Reads the Windows media session (Spotify, browsers, ...) once a second and prints one tab-separated line.
# Commands (toggle/next/previous) arrive as the content of the file passed as the first argument.
param([string]$cmdFile)
$ErrorActionPreference = 'SilentlyContinue'
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$asTask = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]
function Await($op, [Type]$type) { $t = $asTask.MakeGenericMethod($type).Invoke($null, @($op)); $t.Wait(2000) | Out-Null; $t.Result }
[Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType = WindowsRuntime] | Out-Null
[Windows.Storage.Streams.DataReader, Windows.Storage.Streams, ContentType = WindowsRuntime] | Out-Null
$mgr = Await ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])
$lastKey = ''
$tick = 0
while ($true) {
    $s = $mgr.GetCurrentSession()
    if (Test-Path $cmdFile) {
        $cmd = (Get-Content $cmdFile -Raw).Trim()
        Remove-Item $cmdFile
        if ($s) {
            if ($cmd -eq 'toggle') { $s.TryTogglePlayPauseAsync() | Out-Null }
            elseif ($cmd -eq 'next') { $s.TrySkipNextAsync() | Out-Null }
            elseif ($cmd -eq 'previous') { $s.TrySkipPreviousAsync() | Out-Null }
        }
        $tick = 7 # report the new state soon
    }
    if ($tick -le 0) {
        $tick = 10
        if ($s) {
            $p = Await ($s.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
            $info = $s.GetPlaybackInfo()
            $tl = $s.GetTimelineProperties()
            $playing = $info.PlaybackStatus -eq 'Playing'
            $pos = [long]$tl.Position.TotalMilliseconds
            if ($playing) { $pos += [long]([DateTimeOffset]::Now - $tl.LastUpdatedTime).TotalMilliseconds }
            $len = [long]($tl.EndTime - $tl.StartTime).TotalMilliseconds
            $key = "$($p.Title)`t$($p.Artist)"
            $art = '-'
            if ($key -ne $lastKey) {
                $lastKey = $key
                $art = ''
                if ($p.Thumbnail) {
                    $st = Await ($p.Thumbnail.OpenReadAsync()) ([Windows.Storage.Streams.IRandomAccessStreamWithContentType])
                    if ($st -and $st.Size -gt 0 -and $st.Size -lt 4MB) {
                        $r = [Windows.Storage.Streams.DataReader]::new($st)
                        Await ($r.LoadAsync([uint32]$st.Size)) ([uint32]) | Out-Null
                        $bytes = New-Object byte[] $st.Size
                        $r.ReadBytes($bytes)
                        $art = [Convert]::ToBase64String($bytes)
                    }
                }
            }
            $clean = { param($t) ("$t" -replace "[`t`r`n]", ' ') }
            [Console]::Out.WriteLine("M`t$(& $clean $s.SourceAppUserModelId)`t$playing`t$(& $clean $p.Title)`t$(& $clean $p.Artist)`t$pos`t$len`t$art")
        } else {
            $lastKey = ''
            [Console]::Out.WriteLine('N')
        }
        [Console]::Out.Flush()
    }
    $tick--
    Start-Sleep -Milliseconds 100
}
