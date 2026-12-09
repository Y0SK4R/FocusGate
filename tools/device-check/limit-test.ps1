<#
.SYNOPSIS
  Reproduces FocusGate's limit test on a real phone and records timings from the phone's own clock.

.DESCRIPTION
  Sets a one-minute limit on -TestPackage, uses it for -UseSeconds, switches away for -AwaySeconds, returns, and waits
  for the gate to appear WITHOUT another app switch. Then taps "Back to home", reopens the app and checks the gate
  returns. Needs: debug build installed, usage access + overlay allowed (see check-access.ps1), phone unlocked.

  Timestamps come from `date` on the phone and from `logcat -v epoch`, so PC <-> phone clock skew does not matter.

.EXAMPLE
  .\limit-test.ps1 -Serial <your-device-serial> -TestPackage com.sec.android.app.popupcalculator
#>
param(
    [Parameter(Mandatory)] [string]$Serial,
    [Parameter(Mandatory)] [string]$TestPackage,
    [int]$LimitSeconds = 60,
    [int]$UseSeconds = 30,
    [int]$AwaySeconds = 20,
    [int]$GateWaitMaxSeconds = 90,
    [string]$OutDir = (Join-Path $PSScriptRoot '..\out')
)

$ErrorActionPreference = 'Stop'
$script:adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
$script:Serial = $Serial
$OutDir = [IO.Path]::GetFullPath($OutDir) # adb pull fails silently on paths containing ".."
New-Item -ItemType Directory -Force $OutDir | Out-Null

# adb writes harmless notices (e.g. "Activity not started, already on top") to stderr; Windows PowerShell 5.1 would turn
# those into terminating errors under ErrorActionPreference=Stop, so stderr is discarded here.
function Adb { $ErrorActionPreference = 'Continue'; & $script:adb -s $script:Serial @args 2>$null }
function DevMs { [int64](((Adb shell 'date +%s%3N') | Select-Object -First 1).ToString().Trim()) }
function Launch([string]$pkg) {
    # One shell invocation: print the phone's clock, then launch, so the timestamp is as close to the action as possible.
    $out = Adb shell "date +%s%3N; monkey -p $pkg -c android.intent.category.LAUNCHER 1"
    [int64]($out | Select-Object -First 1).ToString().Trim()
}
function FocusGateLog { Adb logcat -d -v epoch -s FocusGate:I }
function ParseLog($lines) {
    foreach ($l in $lines) {
        if ($l -match '^\s*(\d+)\.(\d{3})\s+.*?FocusGate\s*:\s*(.*)$') { [pscustomobject]@{ Ms = [int64]($Matches[1] + $Matches[2]); Text = $Matches[3].Trim() } }
    }
}
function WaitForGate([int64]$afterMs, [int]$maxSeconds) {
    $sw = [Diagnostics.Stopwatch]::StartNew()
    while ($sw.Elapsed.TotalSeconds -lt $maxSeconds) {
        $hit = ParseLog (FocusGateLog) | Where-Object { $_.Text -like 'GATE shown*' -and $_.Ms -ge $afterMs } | Select-Object -First 1
        if ($hit) { return $hit }
        Start-Sleep -Milliseconds 500
    }
    return $null
}
function Pull([string]$remote, [string]$local) { Adb pull $remote $local | Out-Null; Adb shell rm $remote | Out-Null }

$result = [ordered]@{ Serial = $Serial; TestPackage = $TestPackage; LimitSeconds = $LimitSeconds; UseSeconds = $UseSeconds; AwaySeconds = $AwaySeconds }

# --- Preflight -------------------------------------------------------------------------------------------------
$usageOp = (Adb shell appops get app.focusgate GET_USAGE_STATS) -join ' '
$overlayOp = (Adb shell appops get app.focusgate SYSTEM_ALERT_WINDOW) -join ' '
if ($usageOp -notmatch 'allow' -or $overlayOp -notmatch 'allow') { throw "FocusGate lacks access: $usageOp | $overlayOp" }
$result.UsageAccess = 'allow'; $result.Overlay = 'allow'

$result.AndroidVersion = ((Adb shell getprop ro.build.version.release) | Select-Object -First 1).Trim()
$result.Model = ((Adb shell getprop ro.product.model) | Select-Object -First 1).Trim()

# Keep the screen on while plugged in so a screen timeout cannot pause the count mid-test; restored at the end.
$stayOnBefore = ((Adb shell settings get global stay_on_while_plugged_in) | Select-Object -First 1).Trim()
Adb shell svc power stayon usb | Out-Null

try {
    Adb shell input keyevent KEYCODE_WAKEUP | Out-Null
    Adb logcat -c | Out-Null
    Adb shell am broadcast -a app.focusgate.debug.SET_LIMIT -n app.focusgate/.debug.DebugReceiver --es pkg $TestPackage --el ms ($LimitSeconds * 1000) | Out-Null
    Adb shell am start -n app.focusgate/.MainActivity | Out-Null
    Start-Sleep -Seconds 4
    Adb shell am broadcast -a app.focusgate.debug.DUMP -n app.focusgate/.debug.DebugReceiver | Out-Null
    Start-Sleep -Seconds 1
    $row = ParseLog (FocusGateLog) | Where-Object { $_.Text -like "DEBUG row pkg=$TestPackage*" } | Select-Object -Last 1
    if (-not $row) { throw 'FocusGate did not report a row for the test package (is the service running?)' }
    $usedBefore = [int64]([regex]::Match($row.Text, 'used=(\d+)').Groups[1].Value)
    $result.UsedTodayBeforeMs = $usedBefore
    Write-Host "Baseline: $TestPackage counted $usedBefore ms today."
    if ($usedBefore -gt 0) { Write-Warning 'Test app already has counted usage today; the result is not a clean one-minute run.' }

    # --- The scenario ----------------------------------------------------------------------------------------
    $t0 = Launch $TestPackage
    Write-Host "T0 launched test app (phone clock $t0)"
    Start-Sleep -Seconds $UseSeconds
    $t1 = DevMs
    Adb shell input keyevent KEYCODE_HOME | Out-Null
    Write-Host "T1 pressed Home after $([math]::Round(($t1 - $t0) / 1000.0, 1)) s of use"
    Start-Sleep -Seconds $AwaySeconds
    $t2 = Launch $TestPackage
    Write-Host "T2 returned after $([math]::Round(($t2 - $t1) / 1000.0, 1)) s away"
    $result.ActualUseSeconds = [math]::Round(($t1 - $t0) / 1000.0, 1)
    $result.ActualAwaySeconds = [math]::Round(($t2 - $t1) / 1000.0, 1)

    $gate = WaitForGate $t2 $GateWaitMaxSeconds
    if (-not $gate) {
        $result.GateAppeared = $false
        Write-Warning "Gate did not appear within $GateWaitMaxSeconds s of returning."
    } else {
        $result.GateAppeared = $true
        $result.GateAfterReturnSeconds = [math]::Round(($gate.Ms - $t2) / 1000.0, 1)
        $result.GateAfterFirstLaunchSeconds = [math]::Round(($gate.Ms - $t0) / 1000.0, 1)
        Write-Host "GATE appeared $($result.GateAfterReturnSeconds) s after returning (expected about $($LimitSeconds - $UseSeconds) s)"
        Start-Sleep -Milliseconds 900 # let the fade-in finish before the screenshot
        Adb shell screencap -p /sdcard/fg_gate.png | Out-Null
        Pull '/sdcard/fg_gate.png' (Join-Path $OutDir 'gate.png')

        # --- Tap "Back to home" -----------------------------------------------------------------------------
        Adb shell uiautomator dump /sdcard/fg_ui.xml | Out-Null
        $xml = (Adb shell cat /sdcard/fg_ui.xml) -join "`n"
        Adb shell rm /sdcard/fg_ui.xml | Out-Null
        $m = [regex]::Match($xml, 'text="Back to home"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"')
        if (-not $m.Success) { $m = [regex]::Match($xml, 'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"[^>]*?text="Back to home"') }
        $t3 = DevMs
        if ($m.Success) {
            $x = [int](([int]$m.Groups[1].Value + [int]$m.Groups[3].Value) / 2)
            $y = [int](([int]$m.Groups[2].Value + [int]$m.Groups[4].Value) / 2)
            Adb shell input tap $x $y | Out-Null
            $result.BackToHomeTap = "tapped ($x,$y)"
        } else {
            $result.BackToHomeTap = 'button not found in uiautomator dump; pressed Back instead'
            Adb shell input keyevent KEYCODE_BACK | Out-Null
        }
        Write-Host "T3 $($result.BackToHomeTap)"
        Start-Sleep -Seconds 3

        $resumed = (Adb logcat -b events -d -v epoch) | Where-Object { $_ -match 'wm_set_resumed_activity' } | ForEach-Object {
            if ($_ -match '^\s*(\d+)\.(\d{3}).*wm_set_resumed_activity.*?,([\w\.]+/[\w\.\$]+)') { [pscustomobject]@{ Ms = [int64]($Matches[1] + $Matches[2]); Activity = $Matches[3] } }
        } | Where-Object { $_.Ms -ge $t3 }
        $result.ResumedAfterTap = @($resumed | ForEach-Object { $_.Activity })
        $result.LimitedAppResumedAfterTap = [bool]($resumed | Where-Object { $_.Activity -like "$TestPackage/*" })
        $top = ((Adb shell dumpsys activity activities) | Select-String 'topResumedActivity' | Select-Object -First 1).ToString().Trim()
        $result.TopAfterTap = $top
        $regate = ParseLog (FocusGateLog) | Where-Object { $_.Text -like 'GATE shown*' -and $_.Ms -ge $t3 }
        $result.GateShownAgainWithin3sOfTap = [bool]$regate
        Write-Host "Resumed after tap: $($result.ResumedAfterTap -join ', ')"
        Write-Host "Limited app resumed after tap: $($result.LimitedAppResumedAfterTap); gate re-shown within 3 s: $($result.GateShownAgainWithin3sOfTap)"

        # --- Reopen -----------------------------------------------------------------------------------------
        Start-Sleep -Seconds 3
        $t4 = Launch $TestPackage
        $again = WaitForGate $t4 15
        $result.ReopenGateAppeared = [bool]$again
        if ($again) {
            $result.ReopenGateAfterSeconds = [math]::Round(($again.Ms - $t4) / 1000.0, 1)
            Start-Sleep -Milliseconds 900
            Adb shell screencap -p /sdcard/fg_gate2.png | Out-Null
            Pull '/sdcard/fg_gate2.png' (Join-Path $OutDir 'gate-reopen.png')
        }
        Write-Host "Reopen: gate appeared = $($result.ReopenGateAppeared) after $($result.ReopenGateAfterSeconds) s"
    }

    $result.LogTail = @(ParseLog (FocusGateLog) | Select-Object -Last 40 | ForEach-Object { '{0} {1}' -f $_.Ms, $_.Text })
}
finally {
    if ($stayOnBefore -match '^\d+$') { Adb shell settings put global stay_on_while_plugged_in $stayOnBefore | Out-Null }
    Adb shell input keyevent KEYCODE_HOME | Out-Null
}

$json = Join-Path $OutDir 'limit-test.json'
([pscustomobject]$result) | ConvertTo-Json -Depth 4 | Set-Content -Encoding utf8 $json
Write-Host "`nSaved $json"
([pscustomobject]$result) | Format-List
