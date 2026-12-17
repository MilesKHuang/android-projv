# Runs everything the demo can verify without an API key:
#   * JVM unit tests  (Recurrence, MemoryDoc, place-card parsing, session ledger)
#   * connected tests on the running emulator/device (ProjvBridge, HostTools, Keystore)
#   * assembleDebug
# Requirements: JDK 17 in JAVA_HOME, Android SDK (ANDROID_HOME or local.properties),
# a booted emulator or a USB device (skip with -SkipConnected).
param(
    [string]$JavaHome = $env:JAVA_HOME,
    [switch]$SkipConnected
)
$ErrorActionPreference = 'Stop'
if ($JavaHome) { $env:JAVA_HOME = $JavaHome }
if (-not $env:JAVA_HOME) { throw "JAVA_HOME is not set (JDK 17 is required)" }
$project = Join-Path $PSScriptRoot '..'
$gradlew = Join-Path $project 'gradlew.bat'
$tasks = @('testDebugUnitTest', 'assembleDebug')
if (-not $SkipConnected) { $tasks += 'connectedDebugAndroidTest' }
& $gradlew -p $project @tasks --console=plain
if ($LASTEXITCODE -ne 0) { throw "gradle failed" }
