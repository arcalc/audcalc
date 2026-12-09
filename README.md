# audcalc

A native C++20 / Qt6 desktop player that puts YouTube, YouTube Music, Spotify links and SoundCloud behind one search bar, with a mixed-source queue and one-click switching between Audio and Video mode. Runs on Linux and Windows.

## How it works

- **Providers (no accounts or API keys).** YouTube, YouTube Music and SoundCloud are searched in parallel through `yt-dlp` (`--flat-playlist`, results stream in as each source finishes, 300 ms input debounce). Spotify track, album and playlist links are read from Spotify's public embed pages; Spotify has no keyless keyword search, so paste a link.
- **Spotify bridging.** Each Spotify track is matched to a playable YouTube Music, YouTube or SoundCloud result by `artist - title`, scored by duration proximity and title similarity. No Spotify Premium is needed.
- **Playback.** `libmpv` renders into a `QOpenGLWidget`. Page URLs are opened through mpv's `ytdl_hook` (the exact yt-dlp path is passed in `script-opts`, format `bestaudio[ext=m4a]/bestaudio/best` in audio mode); if the hook fails, audcalc resolves direct stream URLs and forwards yt-dlp's `User-Agent`/`Referer`, then falls back to another source. The C numeric locale is set right before `mpv_create()`, and mpv's error log is shown in the status bar. Switching between Audio and Video keeps the playback position.
- **Audio-only by default.** Playback starts in Audio-only mode: `mpv` runs with `vid=no` and yt-dlp requests the best audio stream, so no video is downloaded or decoded and no OpenGL surface is created. The **Audio only / Video** button in the player bar (or `Ctrl+Shift+V`, or Settings > Playback mode) switches to Video mode at the current position; the choice is saved and restored on the next start.
- **Library.** SQLite stores playlists, history and a TTL cache of resolved stream URLs.
- **Smart filter (on by default, Settings).** Hides results whose title says "music" in many languages unless it also says "without music" (for example بدون موسيقى), and mahraganat / mawwal titles.
- **Tools & updates.** Detects yt-dlp, ffmpeg, ffprobe, aria2c, mpv and a JavaScript runtime (deno or node), asks before downloading, and installs official standalone binaries into `~/.local/share/audcalc/bin` (`%LOCALAPPDATA%\audcalc\bin` on Windows) without sudo. On Arch Linux it can offer `pkexec pacman -S --needed ...` for system packages. Settings lists installed and available tools and checks GitHub for new releases.
- **Downloads & playlists.** MP3/M4A/OPUS/FLAC or 1080p/720p/480p/best video, cover art and metadata embedded, aria2c when installed. Cancelling deletes partial files. **Merge Playlists** combines links from any platform, removes duplicates, lets you reorder, then saves, plays or downloads the result.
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


## Android Mobile App (`mobile/` — `audcalc Mobile v3.0.0`)

A native Android companion app built with **Kotlin, Jetpack Compose, Material 3, AndroidX Media3 (ExoPlayer), and Room SQLite** (`minSdk 26` / Android 8.0+, `targetSdk 35`):

- **Direct APK Download:** Grab `audcalc-v3.0.0-android.apk` from [GitHub Releases](https://github.com/arcalc/audcalc/releases/latest) (built automatically by `.github/workflows/build-mobile-apk.yml`).
- **Unified Search & Streaming:** Concurrent Innertube (YouTube / YouTube Music), SoundCloud, and Spotify search with ISRC/duration track bridging, explicit search-button trigger (no auto-search while typing), and 50-item clickable search history.
- **Background Playback, Video & PiP:** `MediaSessionService` notification controls, Audio/Video mode toggle, Picture-in-Picture (PiP), 10-band Equalizer (`32Hz–16kHz` + Preamp + 8 presets), speed (`0.5x–2.0x`), sleep timer, and synced LRC lyrics/captions.
- **Library, Offline Downloads & Themes:** Room SQLite Favorites, Playlists (`.m3u8` import/export), History, Device Media scan, MP3/M4A/OPUS/FLAC/MP4 downloads with instant offline playback, all 12 built-in themes + custom `.json` theme import, bilingual Arabic/English RTL/LTR UI, and mandatory non-optional music blocking.

### Build Android APK Locally

```bash
cd mobile
gradle assembleRelease   # or ./gradlew assembleRelease when wrapper jar is generated
# Output: mobile/app/build/outputs/apk/release/app-release.apk
```

## Layout

```
VERSION         single source of the version number (read by CMake)
install.sh      Linux one-line installer
install.ps1     Windows one-line installer
CMakeLists.txt
src/main.cpp
src/core/       Track types, StreamInfo, ConfigManager, DatabaseManager, QueueManager
src/engine/     MpvEngine, MpvVideoWidget, YtDlpEngine, PlaybackController
src/providers/  IProvider, YouTube, YouTubeMusic, SoundCloud, Spotify (zero-key), SearchAggregator, TrackMatcher, ContentFilter
src/ui/         MainWindow, SearchView, LibraryView, QueuePanel, PlayerBar, NowPlayingView,
                SettingsDialog, CoverLoader, MprisService (Linux D-Bus)
resources/      resources.qrc, styles/light.qss, styles/dark.qss, icons/audcalc.svg
packaging/      linux (PKGBUILD, .desktop), windows (build_windows.ps1, installer.iss)
website/        index.html
mobile/         Native Android app (Kotlin, Jetpack Compose, Media3, Room)
.github/        GitHub Actions APK build workflow
```

Resource paths are `:/styles/light.qss` and `:/styles/dark.qss`.

## Paths

| | Linux | Windows |
|---|---|---|
| Config | `~/.config/audcalc` | `%APPDATA%\audcalc` |
| Cache | `~/.cache/audcalc` | `%LOCALAPPDATA%\audcalc\cache` |

## Legal

Play only content you have the right to access and follow each service's terms of use.


### v3.0.0 Highlights (Desktop & Android Mobile)
- **Unified v3.0.0 Release:** Consistent `3.0.0` versioning across Linux/Windows Desktop (`C++20 / Qt6 / libmpv`) and Android Mobile (`Kotlin / Jetpack Compose / Media3`).
- **Full Mushaf Browser:** 114 Surahs & 30 Juz', Riwayah filters (Hafs, Warsh, Qalun), 12 Featured Reciters + live MP3Quran API v3, Uthmani Ayah text + Sahih International translation + Tafsir Al-Muyassar, and batch download.
- **7 Now-Playing Designs & Palette Tinting:** `Classic`, `Ring`, `Full Art`, `Record/Vinyl`, `Cassette`, `Video Art`, and `Vintage Radio` with `androidx.palette` cover-art color extraction.
- **Multi-Client Stream Extraction:** `IOS` -> `ANDROID_VR` -> `TVHTML5` -> `ANDROID` -> `Piped` -> `Invidious` with `User-Agent`, `Origin`, and `Referer` header forwarding.
- **Cross-Platform Backup & Restore:** `.audcalc-backup.json` export/import across Desktop and Mobile, plus A-B loop repeat, Smart Position Resume, Loudness Normalization, Crossfade, and Android Auto `MediaLibraryService`.
