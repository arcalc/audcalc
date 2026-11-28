# audcalc

A native C++20 / Qt6 desktop player that puts YouTube, Spotify (Free and Premium) and SoundCloud behind one search bar, with a mixed-source queue and one-click switching between Audio and Video mode. Runs on Linux and Windows.

## How it works

- **Providers.** YouTube and SoundCloud are searched through `yt-dlp` (asynchronous JSON extraction). Spotify is searched through its Web API for metadata only.
- **Spotify bridging.** A Spotify track is matched to a playable YouTube or SoundCloud stream by ISRC, duration difference and normalized title and artist. No Spotify Premium is needed.
- **Playback.** `libmpv` renders into a `QOpenGLWidget`. Switching between Audio and Video keeps the playback position. If a stream fails, the next best match from another source is tried.
- **Library.** SQLite stores playlists, history and a TTL cache of resolved stream URLs.
- **Themes.** Warm Parchment and Antique Gold (light), Deep Navy and Cerulean (dark).

## Requirements

| Item | Version |
|---|---|
| Compiler | GCC 11+, Clang 14+ or MSVC 2019 16.11+ (C++20) |
| CMake | 3.21+ |
| Qt | 6.4+ (Widgets, Network, Sql, OpenGLWidgets, Concurrent; DBus optional on Linux) |
| libmpv | 2.x development files |
| yt-dlp | Needed at run time, must be on `PATH` (or set in Settings) |

## Quick Install (One Command)

**Linux** (Arch, Debian/Ubuntu, Fedora, openSUSE, Void, Alpine):

```bash
curl -fsSL https://raw.githubusercontent.com/arcalc/audcalc/main/install.sh | bash
```

**Windows** (PowerShell):

```powershell
irm https://raw.githubusercontent.com/arcalc/audcalc/main/install.ps1 | iex
```

The installers fetch the dependencies, build a Release binary in a temporary folder, install it with a desktop entry (Linux) or Start Menu shortcut (Windows), and check the result. On Windows, Qt 6.4+ (MSVC kit) and the libmpv development files must already be installed; the script finds them in `C:\Qt` and `C:\libmpv`, or you can point to them with `-QtRoot` and `-MpvRoot`.

Pass flags on Linux with `bash -s --`, and on Windows by calling the script as a script block:

```bash
curl -fsSL https://raw.githubusercontent.com/arcalc/audcalc/main/install.sh | bash -s -- --prefix "$HOME/.local" --update
```

```powershell
& ([scriptblock]::Create((irm https://raw.githubusercontent.com/arcalc/audcalc/main/install.ps1))) -Update
```

| Linux flag | Windows flag | What it does |
|---|---|---|
| `--prefix <dir>` | `-Prefix <dir>` | Install location. Linux default `/usr/local` (sudo only when needed; `~/.local` needs none). Windows default `%LOCALAPPDATA%\Programs\audcalc`. |
| `--update` | `-Update` | Fetch the latest `main`, rebuild from scratch and reinstall. |
| `--uninstall` | `-Uninstall` | Remove the binary, desktop entry and icon (Windows: folder, PATH entry and shortcut). Settings and cache are kept. |
| `--purge` | `-Purge` | With uninstall: also delete the config and cache folders. |
| `--no-deps` | `-NoDeps` | Skip installing packages with the system package manager or winget. |
| `--help` | `-Help` | Show the options. |

## Build

### Arch Linux

```bash
sudo pacman -S --needed base-devel cmake qt6-base mpv yt-dlp sqlite
cd audcalc
cmake -S . -B build -DCMAKE_BUILD_TYPE=Release
cmake --build build -j
./build/audcalc
```

Or build the package: `cd packaging/linux && makepkg -si`.

### Windows (MSVC)

```powershell
cmake -S . -B build -DCMAKE_PREFIX_PATH=C:\Qt\6.7.0\msvc2019_64 -DMPV_ROOT=C:\libmpv
cmake --build build --config Release
```

Put `libmpv-2.dll` and `yt-dlp.exe` next to `audcalc.exe`, or run `packaging\windows\build_windows.ps1` to deploy everything with `windeployqt6`. `packaging\windows\installer.iss` builds the Inno Setup installer.

## Layout

```
VERSION         single source of the version number (read by CMake)
install.sh      Linux one-line installer
install.ps1     Windows one-line installer
src/main.cpp
src/core/       Track types, ConfigManager, DatabaseManager, QueueManager
src/engine/     MpvEngine, MpvVideoWidget, YtDlpEngine
src/providers/  IProvider, YouTube, SoundCloud, Spotify, SearchAggregator
src/ui/         MainWindow, SearchView, QueuePanel, PlayerBar, NowPlayingView, SettingsDialog
resources/      resources.qrc, styles/light.qss, styles/dark.qss
packaging/      linux (PKGBUILD, .desktop), windows (build script, installer)
website/        index.html
```

Resource paths are `:/styles/light.qss` and `:/styles/dark.qss`.

## Paths

| | Linux | Windows |
|---|---|---|
| Config | `~/.config/audcalc` | `%APPDATA%\audcalc` |
| Cache | `~/.cache/audcalc` | `%LOCALAPPDATA%\audcalc\cache` |

## Delivery status

This repository is delivered in three parts. Part 1 (this commit) has the website, `CMakeLists.txt`, `README.md`, `main.cpp` and `Track.hpp`. The project does not build until Parts 2 (core, engine, providers) and 3 (UI, resources, packaging) are added.

## Legal

Play only content you have the right to access and follow each service's terms of use.
