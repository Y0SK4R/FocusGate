<#
.SYNOPSIS
  Tiny UI helpers for driving FocusGate on a real phone: list what is on screen, tap a node by its text or
  content description, take a screenshot. Dot-source it, then call the functions.

.EXAMPLE
  . .\ui.ps1 -Serial <your-device-serial>
  Show-Screen                    # what is on screen: text / description / bounds
  Tap-Text 'Add an app'          # tap the centre of the first node whose text or description contains it
  Save-Screenshot C:\temp\a.png  # binary-safe screenshot (do NOT use PowerShell's > redirection for this)
#>
param([Parameter(Mandatory)] [string]$Serial)

$script:adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
$script:serial = $Serial

function Invoke-Adb { $ErrorActionPreference = 'Continue'; & $script:adb -s $script:serial @args 2>$null }

function Get-ScreenNodes {
    Invoke-Adb shell uiautomator dump /sdcard/fg_ui.xml | Out-Null
    $xml = (Invoke-Adb shell cat /sdcard/fg_ui.xml) -join "`n"
    Invoke-Adb shell rm /sdcard/fg_ui.xml | Out-Null
    foreach ($m in [regex]::Matches($xml, '<node [^>]*?text="([^"]*)"[^>]*?content-desc="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"')) {
        [pscustomobject]@{
            Text = [System.Net.WebUtility]::HtmlDecode($m.Groups[1].Value)
            Desc = [System.Net.WebUtility]::HtmlDecode($m.Groups[2].Value)
            X    = [int](([int]$m.Groups[3].Value + [int]$m.Groups[5].Value) / 2)
            Y    = [int](([int]$m.Groups[4].Value + [int]$m.Groups[6].Value) / 2)
            Bounds = "[$($m.Groups[3].Value),$($m.Groups[4].Value)][$($m.Groups[5].Value),$($m.Groups[6].Value)]"
        }
    }
}

function Show-Screen { Get-ScreenNodes | Where-Object { $_.Text -or $_.Desc } | ForEach-Object { '{0,-16} text="{1}" desc="{2}"' -f $_.Bounds, $_.Text, $_.Desc } }

# Accessibility smoke test: lists clickable nodes with no text, description or labelled children. uiautomator marks them
# NAF="true" ("Not Accessibility Friendly") in a --compressed dump; TalkBack would announce them as an unnamed button.
# Found the extended FAB on Today this way. Run it on every screen after a UI change.
function Find-Unlabelled {
    Invoke-Adb shell uiautomator dump --compressed /sdcard/fg_ui.xml | Out-Null
    $xml = (Invoke-Adb shell cat /sdcard/fg_ui.xml) -join "`n"
    Invoke-Adb shell rm /sdcard/fg_ui.xml | Out-Null
    [regex]::Matches($xml, '<node NAF="true"[^>]*?class="([^"]*)"[^>]*?bounds="(\[[^"]*)"') |
        ForEach-Object { [pscustomobject]@{ Class = $_.Groups[1].Value; Bounds = $_.Groups[2].Value } }
}

function Tap-Text([string]$Needle) {
    $n = Get-ScreenNodes | Where-Object { $_.Text -like "*$Needle*" -or $_.Desc -like "*$Needle*" } | Select-Object -First 1
    if (-not $n) { Write-Warning "Nothing on screen matches '$Needle'"; return $false }
    Invoke-Adb shell input tap $n.X $n.Y | Out-Null
    Write-Host "Tapped '$Needle' at ($($n.X),$($n.Y))"
    return $true
}

function Save-Screenshot([string]$Path) {
    $Path = [IO.Path]::GetFullPath($Path)
    Invoke-Adb shell screencap -p /sdcard/fg_shot.png | Out-Null
    Invoke-Adb pull /sdcard/fg_shot.png $Path | Out-Null
    Invoke-Adb shell rm /sdcard/fg_shot.png | Out-Null
    Write-Host "Saved $Path"
}
