# audcalc v3.5.0 installer for Windows (PowerShell 5.1+ or 7+)
#
#   irm https://raw.githubusercontent.com/arcalc/audcalc/main/install.ps1 | iex
#
# With options:
#   & ([scriptblock]::Create((irm https://raw.githubusercontent.com/arcalc/audcalc/main/install.ps1))) -Update
#   & ([scriptblock]::Create((irm https://raw.githubusercontent.com/arcalc/audcalc/main/install.ps1))) -QtRoot C:\Qt\6.7.2\msvc2019_64 -MpvRoot C:\libmpv
param(
    [string]$Prefix = (Join-Path $env:LOCALAPPDATA 'Programs\audcalc'),
    [string]$QtRoot = '',
    [string]$MpvRoot = '',
    [switch]$Update,
    [switch]$Uninstall,
    [switch]$Purge,
    [switch]$NoDeps,
    [switch]$Help
)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
try { [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12 } catch { }

$RepoUrl = 'https://github.com/arcalc/audcalc.git'
$InstallDir = [IO.Path]::GetFullPath($Prefix)
if ((Split-Path $InstallDir -Leaf) -ine 'audcalc') { $InstallDir = Join-Path $InstallDir 'audcalc' }
$TempRoot = Join-Path $env:TEMP ('audcalc-' + [guid]::NewGuid().ToString('N'))

function Write-Step([string]$m) { Write-Host "==> $m" -ForegroundColor Cyan }
function Write-Ok([string]$m)   { Write-Host " ok  $m" -ForegroundColor Green }
function Write-Warn([string]$m) { Write-Host "warn $m" -ForegroundColor Yellow }
function Test-Cmd([string]$n)   { [bool](Get-Command $n -ErrorAction SilentlyContinue) }

function Show-Help {
    @'
audcalc installer (Windows)

  -Prefix <dir>   Install folder (default: %LOCALAPPDATA%\Programs\audcalc)
  -QtRoot <dir>   Qt 6.4+ MSVC kit, e.g. C:\Qt\6.7.2\msvc2019_64
                  (also read from CMAKE_PREFIX_PATH or QT_ROOT_DIR)
  -MpvRoot <dir>  libmpv dev folder with include\mpv\client.h and the DLL
                  (also read from MPV_ROOT)
  -Update         Fetch the latest main, rebuild and reinstall
  -Uninstall      Remove audcalc, its PATH entry and Start Menu shortcut
  -Purge          With -Uninstall: also delete %APPDATA%\audcalc and
                  %LOCALAPPDATA%\audcalc\cache
  -NoDeps         Do not install prerequisites with winget
  -Help           Show this help
'@ | Write-Host
}

function Update-SessionPath {
    $m = [Environment]::GetEnvironmentVariable('Path', 'Machine')
    $u = [Environment]::GetEnvironmentVariable('Path', 'User')
    $env:Path = "$env:Path;$m;$u"
}

function Invoke-Native([string]$Exe, [string[]]$Arguments) {
    & $Exe @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Exe failed with exit code $LASTEXITCODE" }
}

function Get-VsPath {
    $vw = Join-Path ${env:ProgramFiles(x86)} 'Microsoft Visual Studio\Installer\vswhere.exe'
    if (-not (Test-Path $vw)) { return $null }
    $p = & $vw -latest -products * -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath | Select-Object -First 1
    if ($p) { return $p }
    return $null
}

function Import-VsEnv {
    $vs = Get-VsPath
    if (-not $vs) { return $false }
    $bat = Join-Path $vs 'VC\Auxiliary\Build\vcvars64.bat'
    if (-not (Test-Path $bat)) { return $false }
    cmd /c "`"$bat`" >nul 2>&1 && set" | ForEach-Object {
        if ($_ -match '^([^=]+)=(.*)$') { [Environment]::SetEnvironmentVariable($Matches[1], $Matches[2], 'Process') }
    }
    return $true
}

function Install-Deps {
    if (-not (Test-Cmd winget)) {
        throw 'winget not found. Install "App Installer" from the Microsoft Store, or re-run with -NoDeps.'
    }
    $items = @(
        @{ Id = 'Git.Git';           Present = { Test-Cmd git } },
        @{ Id = 'Kitware.CMake';     Present = { Test-Cmd cmake } },
        @{ Id = 'Ninja-build.Ninja'; Present = { Test-Cmd ninja } },
        @{ Id = 'yt-dlp.yt-dlp';     Present = { Test-Cmd yt-dlp } }
    )
    foreach ($i in $items) {
        if (& $i.Present) { Write-Ok "$($i.Id) already available"; continue }
        Write-Step "Installing $($i.Id) with winget"
        winget install -e --id $i.Id --silent --accept-package-agreements --accept-source-agreements
        if ($LASTEXITCODE -ne 0) { throw "winget could not install $($i.Id)" }
        Update-SessionPath
    }
    if (-not (Get-VsPath)) {
        Write-Step 'Installing Visual Studio Build Tools (C++ workload). This can take a while.'
        winget install -e --id Microsoft.VisualStudio.2022.BuildTools --silent --accept-package-agreements --accept-source-agreements `
            --override '--wait --quiet --add Microsoft.VisualStudio.Workload.VCTools --includeRecommended'
        if ($LASTEXITCODE -ne 0) { throw 'winget could not install the Visual Studio Build Tools' }
    }
    Update-SessionPath
}

function Find-QtRoot {
    if ($QtRoot) {
        if (Test-Path (Join-Path $QtRoot 'lib\cmake\Qt6')) { return (Resolve-Path $QtRoot).Path }
        throw "-QtRoot '$QtRoot' does not contain lib\cmake\Qt6 (is it an MSVC Qt 6 kit?)."
    }
    $cands = @()
    if ($env:CMAKE_PREFIX_PATH) { $cands += ($env:CMAKE_PREFIX_PATH -split ';') }
    if ($env:QT_ROOT_DIR) { $cands += $env:QT_ROOT_DIR }
    if (Test-Path 'C:\Qt') {
        $cands += Get-ChildItem 'C:\Qt' -Directory |
            Where-Object { $_.Name -match '^6\.\d+(\.\d+)?$' } |
            Sort-Object { [version]$_.Name } -Descending |
            ForEach-Object { Get-ChildItem $_.FullName -Directory -Filter 'msvc*_64' | Sort-Object Name -Descending | ForEach-Object FullName }
    }
    foreach ($c in $cands) {
        if ($c -and (Test-Path (Join-Path $c 'lib\cmake\Qt6'))) { return (Resolve-Path $c).Path }
    }
    throw @'
Qt 6.4+ (MSVC build) was not found. Install it with the Qt Online Installer, or with aqtinstall:
  pip install aqtinstall
  aqt install-qt windows desktop 6.7.2 win64_msvc2019_64 -O C:\Qt
then pass -QtRoot C:\Qt\6.7.2\msvc2019_64 (or set CMAKE_PREFIX_PATH).
'@
}

function Find-MpvRoot {
    $cands = @()
    if ($MpvRoot) {
        if (Test-Path (Join-Path $MpvRoot 'include\mpv\client.h')) { return (Resolve-Path $MpvRoot).Path }
        throw "-MpvRoot '$MpvRoot' does not contain include\mpv\client.h."
    }
    if ($env:MPV_ROOT) { $cands += $env:MPV_ROOT }
    $cands += 'C:\libmpv', (Join-Path $env:ProgramFiles 'libmpv'), (Join-Path $env:LOCALAPPDATA 'Programs\libmpv')
    foreach ($c in $cands) {
        if ($c -and (Test-Path (Join-Path $c 'include\mpv\client.h'))) { return (Resolve-Path $c).Path }
    }
    throw @'
libmpv development files were not found. Download the libmpv dev archive (mpv-dev-x86_64) for Windows,
extract it to C:\libmpv (it must contain include\mpv\client.h and libmpv-2.dll),
then pass -MpvRoot C:\libmpv (or set MPV_ROOT).
'@
}

# Makes sure an MSVC import library exists next to the headers and returns the DLL path.
function Initialize-Mpv([string]$Root) {
    $files = Get-ChildItem $Root -Recurse -File
    $dll = $files | Where-Object { $_.Name -in 'libmpv-2.dll', 'mpv-2.dll', 'libmpv.dll', 'mpv.dll' } | Select-Object -First 1
    if (-not $dll) { throw "No libmpv DLL (libmpv-2.dll) found under $Root." }

    $lib = $files | Where-Object { $_.Name -in 'mpv.lib', 'libmpv.lib', 'mpv-2.lib', 'libmpv-2.lib' } | Select-Object -First 1
    if ($lib) {
        $dir = $lib.DirectoryName.TrimEnd('\')
        if ($dir -ine $Root.TrimEnd('\') -and $dir -ine (Join-Path $Root 'lib')) { Copy-Item $lib.FullName $Root -Force }
        return $dll.FullName
    }
    $def = $files | Where-Object { $_.Name -in 'mpv.def', 'libmpv.def', 'libmpv-2.def', 'mpv-2.def' } | Select-Object -First 1
    if (-not $def) { throw "No MSVC import library (mpv.lib) and no .def file under $Root." }
    if (-not (Test-Cmd lib)) { throw 'lib.exe not found. Run from a Visual Studio environment or install the Build Tools.' }
    Write-Step 'Generating mpv.lib from the .def file'
    Invoke-Native 'lib' @('/nologo', '/machine:x64', "/def:$($def.FullName)", "/name:$($dll.Name)", "/out:$(Join-Path $Root 'mpv.lib')")
    return $dll.FullName
}

function Set-UserPath([string]$Dir, [bool]$Add) {
    $cur = [Environment]::GetEnvironmentVariable('Path', 'User')
    if (-not $cur) { $cur = '' }
    $parts = @($cur -split ';' | Where-Object { $_ -and ($_.TrimEnd('\') -ine $Dir.TrimEnd('\')) })
    if ($Add) { $parts += $Dir }
    [Environment]::SetEnvironmentVariable('Path', ($parts -join ';'), 'User')
}

function Get-ShortcutPath { Join-Path ([Environment]::GetFolderPath('Programs')) 'audcalc.lnk' }

function Assert-NotRunning {
    if (Get-Process -Name audcalc -ErrorAction SilentlyContinue) { throw 'audcalc is running. Close it and run the installer again.' }
}

function Invoke-Install {
    if (-not $NoDeps) { Install-Deps } else { Write-Step 'Skipping prerequisites (-NoDeps)' }
    if (-not (Import-VsEnv)) {
        throw 'MSVC build tools not found. Install the "Desktop development with C++" workload, or run without -NoDeps.'
    }
    foreach ($t in 'git', 'cmake', 'ninja') { if (-not (Test-Cmd $t)) { throw "$t was not found on PATH." } }
    Assert-NotRunning

    $qt = Find-QtRoot
    $mpv = Find-MpvRoot
    Write-Ok "Qt:   $qt"
    Write-Ok "mpv:  $mpv"
    $mpvDll = Initialize-Mpv $mpv

    New-Item -ItemType Directory -Path $TempRoot -Force | Out-Null
    if ($PSScriptRoot -and (Test-Path (Join-Path $PSScriptRoot 'CMakeLists.txt'))) {
        $src = $PSScriptRoot
        Write-Step "Using local repository: $src"
        if ($Update -and (Test-Path (Join-Path $src '.git'))) { git -C $src pull --ff-only }
    } else {
        $src = Join-Path $TempRoot 'src'
        Write-Step "Cloning $RepoUrl (main)"
        Invoke-Native 'git' @('clone', '--depth', '1', '--branch', 'main', $RepoUrl, $src)
    }
    $ver = ''
    if (Test-Path (Join-Path $src 'VERSION')) { $ver = (Get-Content (Join-Path $src 'VERSION') -Raw).Trim() }

    $build = Join-Path $TempRoot 'build'
    Write-Step "Building audcalc $ver (Release)"
    Invoke-Native 'cmake' @('-S', $src, '-B', $build, '-G', 'Ninja', '-DCMAKE_BUILD_TYPE=Release', "-DCMAKE_PREFIX_PATH=$qt", "-DMPV_ROOT=$mpv")
    Invoke-Native 'cmake' @('--build', $build)

    Write-Step "Installing to $InstallDir"
    if (Test-Path $InstallDir) { Remove-Item $InstallDir -Recurse -Force }
    New-Item -ItemType Directory -Path $InstallDir -Force | Out-Null
    $exe = Join-Path $InstallDir 'audcalc.exe'
    Copy-Item (Join-Path $build 'audcalc.exe') $exe -Force

    $deploy = Join-Path $qt 'bin\windeployqt6.exe'
    if (-not (Test-Path $deploy)) { $deploy = Join-Path $qt 'bin\windeployqt.exe' }
    Invoke-Native $deploy @('--release', '--compiler-runtime', '--no-translations', $exe)
    Copy-Item $mpvDll $InstallDir -Force

    $ytDest = Join-Path $InstallDir 'yt-dlp.exe'
    $copied = $false
    $yt = Get-Command yt-dlp -ErrorAction SilentlyContinue
    if ($yt -and $yt.Source -like '*.exe') {
        try { Copy-Item $yt.Source $ytDest -Force; $copied = (Get-Item $ytDest).Length -gt 1MB } catch { $copied = $false }
    }
    if (-not $copied) {
        Write-Step 'Downloading yt-dlp.exe'
        Invoke-WebRequest 'https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp.exe' -OutFile $ytDest
    }

    Set-UserPath $InstallDir $true
    $env:Path = "$env:Path;$InstallDir"

    $ws = New-Object -ComObject WScript.Shell
    $sc = $ws.CreateShortcut((Get-ShortcutPath))
    $sc.TargetPath = $exe
    $sc.WorkingDirectory = $InstallDir
    $sc.Description = 'audcalc'
    $sc.Save()

    $p = Start-Process -FilePath $exe -ArgumentList '--version' -Wait -PassThru -WindowStyle Hidden
    if ($p.ExitCode -eq 0) { Write-Ok 'audcalc starts correctly' } else { Write-Warn "audcalc --version exited with code $($p.ExitCode)" }
    Write-Ok "audcalc $ver is installed in $InstallDir. Open a new terminal and run: audcalc"
}

function Invoke-Uninstall {
    Assert-NotRunning
    if (Test-Path $InstallDir) { Remove-Item $InstallDir -Recurse -Force; Write-Ok "removed $InstallDir" }
    else { Write-Warn "$InstallDir does not exist" }
    Set-UserPath $InstallDir $false
    $lnk = Get-ShortcutPath
    if (Test-Path $lnk) { Remove-Item $lnk -Force; Write-Ok 'removed Start Menu shortcut' }
    if ($Purge) {
        foreach ($d in (Join-Path $env:APPDATA 'audcalc'), (Join-Path $env:LOCALAPPDATA 'audcalc\cache')) {
            if (Test-Path $d) { Remove-Item $d -Recurse -Force; Write-Ok "removed $d" }
        }
    } else {
        Write-Step 'Kept %APPDATA%\audcalc and %LOCALAPPDATA%\audcalc\cache (use -Uninstall -Purge to delete them)'
    }
    Write-Ok 'audcalc has been uninstalled'
}

function Invoke-Main {
    if ($Help) { Show-Help; return }
    if ($Purge -and -not $Uninstall) { throw '-Purge can only be used together with -Uninstall.' }
    if ($Update -and $Uninstall) { throw '-Update and -Uninstall cannot be combined.' }
    if ($Uninstall) { Invoke-Uninstall } else { Invoke-Install }
}

try {
    Invoke-Main
} catch {
    Write-Host "error: $($_.Exception.Message)" -ForegroundColor Red
    $global:LASTEXITCODE = 1
} finally {
    if (Test-Path $TempRoot) { Remove-Item $TempRoot -Recurse -Force -ErrorAction SilentlyContinue }
}
