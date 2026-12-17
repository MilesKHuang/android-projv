# Builds libprojv_jni.so for the Android ABIs and drops the stripped libraries into
# app/src/main/jniLibs/ (x86_64 for the emulator, arm64-v8a for devices).
#
# Requirements:
#   * Android SDK with an NDK (r27c tested) and SDK CMake + Ninja
#       sdk location: $env:ANDROID_HOME, else $env:LOCALAPPDATA\Android\Sdk
#       ndk location: $env:ANDROID_NDK_HOME, else the newest folder under sdk\ndk
#   * a proJV checkout next to this repository (../proJV) or -ProjvRoot <path>
param(
    [string]$ProjvRoot = (Join-Path $PSScriptRoot '..\..\proJV'),
    [string]$Abis = 'x86_64,arm64-v8a'
)
$ErrorActionPreference = 'Stop'

$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
if (-not (Test-Path $sdk)) { throw "Android SDK not found at $sdk (set ANDROID_HOME)" }

# newest SDK cmake that ships ninja
$cmakeDir = Get-ChildItem (Join-Path $sdk 'cmake') -Directory -ErrorAction SilentlyContinue |
    Sort-Object Name -Descending | Select-Object -First 1
if (-not $cmakeDir) { throw "SDK CMake not found under $sdk\cmake (install it in the SDK Manager)" }
$cmake = Join-Path $cmakeDir.FullName 'bin\cmake.exe'
$ninja = Join-Path $cmakeDir.FullName 'bin\ninja.exe'

$ndkDir = $env:ANDROID_NDK_HOME
if (-not $ndkDir) {
    $ndkDir = (Get-ChildItem (Join-Path $sdk 'ndk') -Directory -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending | Select-Object -First 1).FullName
}
if (-not $ndkDir -or -not (Test-Path $ndkDir)) { throw "NDK not found (set ANDROID_NDK_HOME or install an NDK)" }
Write-Host "SDK    $sdk"
Write-Host "NDK    $ndkDir"

$toolchain = Join-Path $ndkDir 'build\cmake\android.toolchain.cmake'
$strip = Join-Path $ndkDir 'toolchains\llvm\prebuilt\windows-x86_64\bin\llvm-strip.exe'
$native = Join-Path $PSScriptRoot '..\native'
$buildRoot = Join-Path $PSScriptRoot '..\build'
$jniLibs = Join-Path $PSScriptRoot '..\app\src\main\jniLibs'
$rootPath = (Resolve-Path $ProjvRoot).Path

foreach ($abi in $Abis.Split(',')) {
    $b = Join-Path $buildRoot "native-$abi"
    Write-Host "== configure $abi"
    & $cmake -S $native -B $b -G Ninja -DCMAKE_TOOLCHAIN_FILE=$toolchain -DANDROID_ABI=$abi `
        -DANDROID_PLATFORM=android-26 -DCMAKE_BUILD_TYPE=Release -DCMAKE_MAKE_PROGRAM=$ninja `
        "-DPROJV_ROOT=$rootPath"
    if ($LASTEXITCODE -ne 0) { throw "configure failed for $abi" }
    Write-Host "== build $abi"
    & $cmake --build $b --parallel
    if ($LASTEXITCODE -ne 0) { throw "build failed for $abi" }
    $dst = Join-Path $jniLibs $abi
    New-Item -ItemType Directory -Force -Path $dst | Out-Null
    & $strip --strip-unneeded -o (Join-Path $dst 'libprojv_jni.so') (Join-Path $b 'libprojv_jni.so')
    if ($LASTEXITCODE -ne 0) { throw "strip failed for $abi" }
    Write-Host "== $abi -> $dst\libprojv_jni.so"
}
