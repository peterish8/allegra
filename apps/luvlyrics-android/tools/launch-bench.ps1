# Cold-launch timing, alternating between apps so a slow moment on the computer hits all of them.
#   .\tools\launch-bench.ps1 -Serial emulator-5590 -Apps "a.b/.Main","c.d/.Main" -Runs 5 -Out results.csv
# "displayed" is Android's first frame. "fully" is reportFullyDrawn, sent only by apps that call it.
# Waits only until the app reports ready (at most -Settle ms), so five runs of two apps take under a minute.
# Emulator numbers compare apps on one machine. They are never phone numbers.
param([Parameter(Mandatory)][string]$Serial, [Parameter(Mandatory)][string[]]$Apps, [int]$Runs = 5, [int]$Settle = 1500, [string]$Out)
$adb = Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'
$rows = foreach ($i in 1..$Runs) {
    $order = if ($i % 2) { $Apps } else { $Apps[($Apps.Count - 1)..0] }
    foreach ($app in $order) {
        $pkg = $app.Split('/')[0]
        # One adb call per launch: every extra call costs more than the thing being measured.
        $text = (& $adb -s $Serial shell "am force-stop $pkg; input keyevent KEYCODE_HOME; sleep 0.6; logcat -c; am start -W -n $app") -join "`n"
        $total = [regex]::Match($text, 'TotalTime: (\d+)').Groups[1].Value
        $state = [regex]::Match($text, 'LaunchState: (\w+)').Groups[1].Value
        $fully = $null; $until = (Get-Date).AddMilliseconds($Settle)
        do {
            $log = (& $adb -s $Serial logcat -d -s ActivityTaskManager:I) -join "`n"
            $m = [regex]::Match($log, 'Fully drawn ' + [regex]::Escape($pkg) + '\S*: \+(?:(\d+)s)?(\d+)ms')
            if ($m.Success) { $fully = [int]('0' + $m.Groups[1].Value) * 1000 + [int]$m.Groups[2].Value }
        } while ($null -eq $fully -and (Get-Date) -lt $until)
        [pscustomobject]@{ run = $i; app = $pkg; state = $state; displayed = if ($total) { [int]$total } else { $null }; fully = $fully }
    }
}
if ($Out) { $rows | Export-Csv $Out -NoTypeInformation }
function Mid($v, $p) { $s = @($v | Where-Object { $null -ne $_ } | Sort-Object); if (!$s.Count) { return '-' }; $s[[math]::Min($s.Count - 1, [math]::Ceiling($p * $s.Count) - 1)] }
$rows | Group-Object app | ForEach-Object {
    [pscustomobject]@{ app = $_.Name; n = $_.Count; cold = @($_.Group | Where-Object state -eq 'COLD').Count
        displayed_p50 = Mid $_.Group.displayed .5; displayed_max = Mid $_.Group.displayed 1; fully_p50 = Mid $_.Group.fully .5; fully_max = Mid $_.Group.fully 1 }
} | Format-Table -AutoSize
