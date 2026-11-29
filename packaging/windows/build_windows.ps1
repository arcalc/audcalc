# Builds audcalc in Release mode and collects everything needed to run it
# (Qt DLLs through windeployqt6, libmpv, yt-dlp) into dist\audcalc.
#
#   powershell -File packaging\windows\build_windows.ps1 -QtRoot C:\Qt\6.7.2\msvc2019_64 -MpvRoot C:\libmpv
#   powershell -File packaging\windows\build_windows.ps1 -QtRoot ... -MpvRoot ... -Installer
param(
    [string]$QtRoot = '',
    [string]$MpvRoot = '',
    [string]$BuildDir = '',
    [string]$OutDir = '',
    [switch]$Installer
)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
if (-not $BuildDir) { $BuildDir = Join-Path $RepoRoot 'build' }
if (-not $OutDir) { $OutDir = Join-Path $RepoRoot 'dist\audcalc' }
$Version = (Get-Content (Join-Path $RepoRoot 'VERSION') -Raw).Trim()

function Test-Cmd([string]$n) { [bool](Get-Command $n -ErrorAction SilentlyContinue) }
function Invoke-Native([string]$Exe, [string[]]$Arguments) {
    & $Exe @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Exe failed with exit code $LASTEXITCODE" }
}

# Qt and libmpv locations: parameters first, then environment variables.
if (-not $QtRoot) {
    foreach ($p in ($env:CMAKE_PREFIX_PATH -split ';')) {
        if ($p -and (Test-Path (Join-Path $p 'lib\cmake\Qt6'))) { $QtRoot = $p; break }
    }
}
if (-not $QtRoot -and $env:QT_ROOT_DIR) { $QtRoot = $env:QT_ROOT_DIR }
if (-not $QtRoot -or -not (Test-Path (Join-Path $QtRoot 'lib\cmake\Qt6'))) {
    throw 'Qt 6.4+ (MSVC kit) not found. Pass -QtRoot C:\Qt\6.x.y\msvc2019_64 or set CMAKE_PREFIX_PATH.'
}
if (-not $MpvRoot) { $MpvRoot = $env:MPV_ROOT }
if (-not $MpvRoot -or -not (Test-Path (Join-Path $MpvRoot 'include\mpv\client.h'))) {
    throw 'libmpv development files not found. Pass -MpvRoot C:\libmpv or set MPV_ROOT.'
}
$QtRoot = (Resolve-Path $QtRoot).Path
$MpvRoot = (Resolve-Path $MpvRoot).Path

# MSVC environment (when not already running in a developer prompt).
if (-not (Test-Cmd cl)) {
    $vswhere = Join-Path ${env:ProgramFiles(x86)} 'Microsoft Visual Studio\Installer\vswhere.exe'
    if (-not (Test-Path $vswhere)) { throw 'Visual Studio Build Tools were not found.' }
    $vs = & $vswhere -latest -products * -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath | Select-Object -First 1
    if (-not $vs) { throw 'The C++ build tools workload is not installed.' }
    $bat = Join-Path $vs 'VC\Auxiliary\Build\vcvars64.bat'
    cmd /c "`"$bat`" >nul 2>&1 && set" | ForEach-Object {
        if ($_ -match '^([^=]+)=(.*)$') { [Environment]::SetEnvironmentVariable($Matches[1], $Matches[2], 'Process') }
    }
}
if (-not (Test-Cmd cmake)) { throw 'cmake was not found on PATH.' }

# Generate mpv.lib from the .def file when only the DLL was shipped.
$mpvDll = Get-ChildItem $MpvRoot -Recurse -File |
    Where-Object { $_.Name -in 'libmpv-2.dll', 'mpv-2.dll', 'libmpv.dll', 'mpv.dll' } | Select-Object -First 1
if (-not $mpvDll) { throw "No libmpv DLL found under $MpvRoot." }
$hasLib = Get-ChildItem $MpvRoot -Recurse -File |
    Where-Object { $_.Name -in 'mpv.lib', 'libmpv.lib', 'mpv-2.lib', 'libmpv-2.lib' } | Select-Object -First 1
if (-not $hasLib) {
    $def = Get-ChildItem $MpvRoot -Recurse -File | Where-Object { $_.Extension -eq '.def' } | Select-Object -First 1
    if (-not $def) { throw "No MSVC import library (mpv.lib) and no .def file under $MpvRoot." }
    Write-Host "==> Generating mpv.lib from $($def.Name)"
    Invoke-Native 'lib' @('/nologo', '/machine:x64', "/def:$($def.FullName)", "/name:$($mpvDll.Name)", "/out:$(Join-Path $MpvRoot 'mpv.lib')")
}

Write-Host "==> Configuring audcalc $Version (Release)"
$generator = @()
if (Test-Cmd ninja) { $generator = @('-G', 'Ninja') }
Invoke-Native 'cmake' (@('-S', $RepoRoot, '-B', $BuildDir) + $generator +
    @('-DCMAKE_BUILD_TYPE=Release', "-DCMAKE_PREFIX_PATH=$QtRoot", "-DMPV_ROOT=$MpvRoot"))

Write-Host '==> Building'
Invoke-Native 'cmake' @('--build', $BuildDir, '--config', 'Release')

$exe = Join-Path $BuildDir 'audcalc.exe'
if (-not (Test-Path $exe)) { $exe = Join-Path $BuildDir 'Release\audcalc.exe' }
if (-not (Test-Path $exe)) { throw 'audcalc.exe was not produced.' }

Write-Host "==> Collecting files in $OutDir"
if (Test-Path $OutDir) { Remove-Item $OutDir -Recurse -Force }
New-Item -ItemType Directory -Path $OutDir -Force | Out-Null
$target = Join-Path $OutDir 'audcalc.exe'
Copy-Item $exe $target -Force

$deploy = Join-Path $QtRoot 'bin\windeployqt6.exe'
if (-not (Test-Path $deploy)) { $deploy = Join-Path $QtRoot 'bin\windeployqt.exe' }
Invoke-Native $deploy @('--release', '--compiler-runtime', '--no-translations', $target)

Copy-Item $mpvDll.FullName $OutDir -Force

$ytDest = Join-Path $OutDir 'yt-dlp.exe'
$yt = Get-Command yt-dlp -ErrorAction SilentlyContinue
$copied = $false
if ($yt -and $yt.Source -like '*.exe') {
    try { Copy-Item $yt.Source $ytDest -Force; $copied = (Get-Item $ytDest).Length -gt 1MB } catch { $copied = $false }
}
if (-not $copied) {
    Write-Host '==> Downloading yt-dlp.exe'
    Invoke-WebRequest 'https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp.exe' -OutFile $ytDest
}

Write-Host "==> Done: $OutDir"

if ($Installer) {
    $iscc = Get-Command iscc -ErrorAction SilentlyContinue
    if (-not $iscc) {
        foreach ($candidate in @("${env:ProgramFiles(x86)}\Inno Setup 6\ISCC.exe", "$env:ProgramFiles\Inno Setup 6\ISCC.exe", "$env:LOCALAPPDATA\Programs\Inno Setup 6\ISCC.exe")) {
            if (Test-Path $candidate) { $iscc = Get-Item $candidate; break }
        }
    }
    if (-not $iscc) { throw 'Inno Setup 6 (ISCC.exe) was not found. Install it from https://jrsoftware.org/isinfo.php' }
    $isccPath = if ($iscc -is [System.Management.Automation.ApplicationInfo]) { $iscc.Source } else { $iscc.FullName }
    Write-Host '==> Building the installer'
    Invoke-Native $isccPath @((Join-Path $PSScriptRoot 'installer.iss'))
    Write-Host "==> Installer written to $(Join-Path $RepoRoot 'dist')"
}
