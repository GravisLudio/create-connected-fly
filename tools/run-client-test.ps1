# Runs the client game test (real Minecraft with a window, its own world, screenshots) ONLY when it is safe:
#  - no Minecraft is open (javaw.exe, or a java running the Minecraft client), so nobody's game is disturbed;
#  - there is enough free RAM (the client with Create Fly needs ~3 GB).
# Usage:
#   .\tools\run-client-test.ps1                       run it (a Minecraft window opens for ~3 min and closes itself)
#   .\tools\run-client-test.ps1 -CheckOnly            only say whether it would be safe to run
#   .\tools\run-client-test.ps1 -ReportOnly           summarise the last run (markers, screenshots, log errors)
#   .\tools\run-client-test.ps1 -CreateFly 26.2-rc-2-6.0.9-1 -Minecraft 26.2-rc-2   test against the older Create Fly
# Verdict: the "[CC-TEST] ALL OK" line, not Gradle's status (the task can end FAILED on the shutdown watchdog).
param(
    [string]$Project = (Join-Path $PSScriptRoot '..'),
    [int]$MinimumMB = 3000,
    [int]$TimeoutMin = 15,
    [string]$Log = (Join-Path $env:TEMP 'create-connected-client-test.log'),
    [string]$CreateFly = '',
    [string]$Minecraft = '',
    [switch]$CheckOnly,
    [switch]$ReportOnly
)
$ErrorActionPreference = 'Stop'
$Project = (Resolve-Path $Project).Path
$runDir = Join-Path $Project 'build\run\clientGameTest'

function Report {
    Write-Host ''
    Write-Host '=== Test markers ==='
    if (Test-Path $Log) {
        $marks = Select-String -Path $Log -Pattern '\[CC-TEST\]' | ForEach-Object { $_.Line }
        if ($marks) { $marks | ForEach-Object { Write-Host $_ } } else { Write-Host '(no [CC-TEST] marker: the test never started)' }
    } else { Write-Host "(no log at $Log)" }
    Write-Host ''
    Write-Host '=== Screenshots ==='
    $shots = Get-ChildItem (Join-Path $runDir 'screenshots') -Filter *.png -ErrorAction SilentlyContinue | Sort-Object Name
    if ($shots) { $shots | ForEach-Object { Write-Host ('{0,-70} {1,6} KB' -f $_.FullName, [int]($_.Length / 1KB)) } } else { Write-Host '(none)' }
    Write-Host ''
    Write-Host '=== Game log: errors, exceptions, mixin failures ==='
    $gameLog = Join-Path $runDir 'logs\latest.log'
    if (Test-Path $gameLog) {
        $bad = Select-String -Path $gameLog -Pattern '/ERROR\]|/FATAL\]|Exception|InvalidInjection|Mixin apply failed|MixinApplyError' | ForEach-Object { $_.Line }
        if ($bad) { $bad | Select-Object -First 60 | ForEach-Object { Write-Host $_ } } else { Write-Host '(clean)' }
    } else { Write-Host '(no latest.log yet)' }
    $crash = Get-ChildItem (Join-Path $runDir 'crash-reports') -ErrorAction SilentlyContinue | Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if ($crash) { Write-Host "Latest crash report: $($crash.FullName) ($($crash.LastWriteTime))" }
}

if ($ReportOnly) { Report; return }

$open = @()
$open += Get-Process javaw -ErrorAction SilentlyContinue | ForEach-Object { "javaw PID $($_.Id) ($([int]($_.WorkingSet64 / 1MB)) MB)" }
$open += Get-CimInstance Win32_Process -Filter "Name = 'java.exe'" -ErrorAction SilentlyContinue |
    Where-Object { $_.CommandLine -match 'net\.minecraft\.client\.main\.Main|KnotClient|DevLaunchInjector' } |
    ForEach-Object { "java PID $($_.ProcessId) (Minecraft client)" }
$freeMB = [int](Get-Counter '\Memory\Available MBytes').CounterSamples[0].CookedValue
Write-Host "Free RAM: $freeMB MB (minimum $MinimumMB MB). Minecraft open: $(if ($open) { $open -join '; ' } else { 'no' })"
if ($open) { Write-Host 'NOT STARTING: a Minecraft is open. Close it and run again.'; exit 2 }
if ($freeMB -lt $MinimumMB) { Write-Host "NOT STARTING: not enough free RAM ($freeMB MB < $MinimumMB MB)."; exit 3 }
if ($CheckOnly) { Write-Host 'It would be safe to run (nothing started: -CheckOnly).'; exit 0 }

Remove-Item (Join-Path $runDir 'screenshots') -Recurse -Force -ErrorAction SilentlyContinue
Remove-Item $Log, "$Log.err" -ErrorAction SilentlyContinue
# Without this, a run that never got as far as starting the game reports the previous run's log.
Remove-Item (Join-Path $runDir 'logs\latest.log') -ErrorAction SilentlyContinue
$gradleArgs = @('runClientGameTest', '--offline', '--console=plain', '-Dorg.gradle.daemon=false', '-Dorg.gradle.jvmargs=-Xmx1g')
# Quoted as single arguments: PowerShell splits a bare -Pname=1.2.3 at the dot.
if ($CreateFly) { $gradleArgs += "-Pcreate_fly_version=$CreateFly" }
if ($Minecraft) { $gradleArgs += "-Pminecraft_version=$Minecraft" }

Write-Host "Starting $($gradleArgs -join ' ') (a Minecraft window opens; do not touch it)..."
$gradle = Start-Process -FilePath (Join-Path $Project 'gradlew.bat') -ArgumentList $gradleArgs -WorkingDirectory $Project `
    -RedirectStandardOutput $Log -RedirectStandardError "$Log.err" -PassThru -WindowStyle Hidden
try { $gradle.PriorityClass = 'BelowNormal' } catch { }
$deadline = (Get-Date).AddMinutes($TimeoutMin)
$verdictSeen = $null
while (-not $gradle.HasExited -and (Get-Date) -lt $deadline) {
    Start-Sleep -Seconds 5
    if (-not $verdictSeen -and (Test-Path $Log) -and (Select-String -Path $Log -Pattern '\[CC-TEST\] (ALL OK|FAILED CHECKS)' -Quiet)) { $verdictSeen = Get-Date }
    if ($verdictSeen -and ((Get-Date) - $verdictSeen).TotalSeconds -gt 60) { break }
}
if (-not $gradle.HasExited) {
    Write-Host "Stopping MY Gradle (PID $($gradle.Id)) and its children: the test finished or took over $TimeoutMin min."
    & taskkill.exe /PID $gradle.Id /T /F | Out-Null
}
Report
Write-Host ''
Write-Host "Full log: $Log (and $Log.err)"
