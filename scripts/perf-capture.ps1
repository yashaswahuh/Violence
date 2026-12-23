<#
.SYNOPSIS
  Measures how smooth the app is while scrolling, on a phone connected with adb (USB or wireless).
  Writes the numbers and a Perfetto trace to perf-out\<time>\ so they can be read and compared.

.DESCRIPTION
  Run it on the computer that has adb. The phone must be unlocked, USB debugging on, and the app
  (a release or benchmark build, NOT a debug build) installed. It never changes the app or its data.

  What it does, in order:
    1. resets the app's frame statistics,
    2. opens the app and scrolls the screen up and down with synthetic swipes (the same on every run),
    3. records a 15 second Perfetto trace while it scrolls,
    4. saves `dumpsys gfxinfo` (janky frame percentage and frame-time percentiles) and the raw frame stats.

  Run it once per setting you want to compare (Violence Style off, on with Motion Off, on with
  Motion Normal) and give each run a -Label, then send the whole perf-out folder.

.PARAMETER Package
  The installed app's package. Find it with:  adb shell pm list packages | findstr violence
  Default is the benchmark build.

.PARAMETER Label
  Free text added to the folder name, for example style-off or style-on-motion-normal.

.PARAMETER Swipes
  How many up/down swipe pairs to perform (default 8).

.EXAMPLE
  .\scripts\perf-capture.ps1 -Label style-off
  .\scripts\perf-capture.ps1 -Package com.yashaswahuh.violencemusic.dev.benchmark -Label style-on-motion-normal
#>
param(
    [string]$Package = 'com.yashaswahuh.violencemusic.dev.benchmark',
    [string]$Label = 'run',
    [int]$Swipes = 8
)

$ErrorActionPreference = 'Continue'
$root = Split-Path $PSScriptRoot -Parent
Set-Location $root

function Adb { & adb @args }

if (-not (Get-Command adb -ErrorAction SilentlyContinue)) {
    Write-Host 'adb was not found. Install Android platform-tools and add it to PATH.' -ForegroundColor Red
    exit 1
}
$devices = (Adb devices) -match "`tdevice$"
if (-not $devices) {
    Write-Host 'No phone found. Unlock it, enable USB debugging and run: adb devices' -ForegroundColor Red
    exit 1
}
$installed = Adb shell pm list packages $Package
if (-not ($installed -match [regex]::Escape($Package))) {
    Write-Host "Package $Package is not installed. Run: adb shell pm list packages | findstr violence" -ForegroundColor Red
    exit 1
}
$debuggable = Adb shell "run-as $Package id" 2>$null
if ($debuggable -match 'uid=') {
    Write-Host 'WARNING: this is a DEBUGGABLE build. Debug builds are several times slower; measure a release or benchmark build.' -ForegroundColor Yellow
}

$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$out = Join-Path $root "perf-out\$stamp-$Label"
New-Item -ItemType Directory -Force $out | Out-Null

# Phone facts, so a result is never separated from what it was measured on.
@(
    "model:   $(Adb shell getprop ro.product.model)",
    "android: $(Adb shell getprop ro.build.version.release) (API $(Adb shell getprop ro.build.version.sdk))",
    "soc:     $(Adb shell getprop ro.soc.model)",
    "size:    $(Adb shell wm size)",
    "refresh: $((Adb shell dumpsys display | Select-String -Pattern 'fps=' | Select-Object -First 1).Line.Trim())",
    "battery: $((Adb shell dumpsys battery | Select-String -Pattern 'level|temperature' | ForEach-Object { $_.Line.Trim() }) -join ', ')",
    "thermal: $((Adb shell dumpsys thermalservice | Select-String -Pattern 'Thermal Status' | Select-Object -First 1).Line.Trim())",
    "package: $Package  label: $Label"
) | Set-Content (Join-Path $out 'device.txt') -Encoding utf8

# Screen geometry for the swipes: centre column, from 75 percent down to 25 percent of the height.
$size = (Adb shell wm size) -replace '.*: ', ''
$w, $h = $size.Trim() -split 'x' | ForEach-Object { [int]$_ }
$x = [int]($w / 2)
$yLow = [int]($h * 0.75)
$yHigh = [int]($h * 0.25)

Write-Host "Opening the app..."
Adb shell monkey -p $Package -c android.intent.category.LAUNCHER 1 | Out-Null
Start-Sleep -Seconds 6

Adb shell dumpsys gfxinfo $Package reset | Out-Null

Write-Host "Recording a 15 second trace and scrolling $Swipes times..."
$remote = '/data/misc/perfetto-traces/violence.pftrace'
$trace = Start-Process -FilePath adb -NoNewWindow -PassThru -ArgumentList @(
    'shell', 'perfetto', '-o', $remote, '-t', '15s',
    'sched', 'freq', 'idle', 'gfx', 'view', 'wm', 'am', 'input', 'binder_driver', 'dalvik', 'res'
)
Start-Sleep -Seconds 2
for ($i = 0; $i -lt $Swipes; $i++) {
    Adb shell input swipe $x $yLow $x $yHigh 350 | Out-Null   # scroll down
    Start-Sleep -Milliseconds 400
    Adb shell input swipe $x $yHigh $x $yLow 350 | Out-Null   # and back up
    Start-Sleep -Milliseconds 400
}
$trace | Wait-Process -Timeout 30 -ErrorAction SilentlyContinue

Adb shell dumpsys gfxinfo $Package | Set-Content (Join-Path $out 'gfxinfo.txt') -Encoding utf8
Adb shell dumpsys gfxinfo $Package framestats | Set-Content (Join-Path $out 'framestats.txt') -Encoding utf8
Adb pull $remote (Join-Path $out 'trace.pftrace') | Out-Null
Adb shell rm $remote | Out-Null

$summary = Get-Content (Join-Path $out 'gfxinfo.txt') | Select-String -Pattern 'Total frames rendered|Janky frames|50th percentile|90th percentile|95th percentile|99th percentile|Number Missed Vsync|Number High input latency|Number Slow UI thread|Number Slow bitmap uploads|Number Slow issue draw commands|Number Frame deadline missed'
$summary | ForEach-Object { $_.Line.Trim() } | Set-Content (Join-Path $out 'summary.txt') -Encoding utf8

Write-Host ''
Write-Host "Saved to $out" -ForegroundColor Green
Get-Content (Join-Path $out 'summary.txt')
Write-Host ''
Write-Host 'Send the whole folder (device.txt, summary.txt, gfxinfo.txt, trace.pftrace).'
