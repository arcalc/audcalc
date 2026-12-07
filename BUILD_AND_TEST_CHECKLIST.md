# audcalc v1.7.0 — Build & Test Checklist

## Build Instructions

### Linux (Wayland / X11)
```bash
cmake -B build -DCMAKE_BUILD_TYPE=Release
cmake --build build -j$(nproc)
./build/audcalc
```

### Windows (MSVC / MinGW)
```powershell
cmake -B build -DMPV_ROOT="C:\path\to\libmpv"
cmake --build build --config Release
.\build\Release\audcalc.exe
```

---

## Verification Checklist

1. **Local Audio / Music Playback (`.mp3`, `.flac`, `.opus`)**
   - [ ] Play a local `.mp3`, `.flac`, or `.opus` track.
   - [ ] Confirm audio plays immediately at the saved volume (`mute=no`, `ao=pipewire,pulse,alsa,wasapi`).
   - [ ] Confirm `NowPlayingView` stays in audio mode with metadata/cover/visualizer without stalling on video initialization.
   - [ ] Confirm track advances to the next queue item on EOF (`keep-open=yes` + `eof-reached`).

2. **Local Video Playback (`.mp4`, `.mkv`)**
   - [ ] Switch to Video mode (`Ctrl+Shift+V` or player bar toggle) and play a local `.mp4` or `.mkv` file.
   - [ ] Confirm `MpvVideoWidget` initializes OpenGL 3.3 Core Profile with native `wl_display` (Wayland) or `Display*` (X11) and renders frames cleanly without clipping or black screen.
   - [ ] Resize window and verify HiDPI / `devicePixelRatioF()` scaling.

3. **Online Search & `yt-dlp` Stream Playback**
   - [ ] Search via YouTube / YouTube Music / SoundCloud and play an audio-only music stream.
   - [ ] Play an adaptive video+audio stream (`bv*+ba/b`) in Video mode; confirm `audio-files` attaches the separate audio track in sync and HTTP headers (`User-Agent`, `Referer`) prevent `403 Forbidden`.
   - [ ] Confirm any playback/yt-dlp error surfaces in the status bar instead of failing silently.

4. **Multi-Theme Engine & Persistence**
   - [ ] Switch across all 12 built-in themes from the top bar quick-switcher, sidebar cycle button, and Settings visual swatch picker without interrupting active playback.
   - [ ] Verify custom `.json` theme loading from `~/.config/audcalc/themes/` (Linux) or `%APPDATA%\audcalc\themes\` (Windows).
   - [ ] Restart `audcalc` and confirm the selected theme persists via `QSettings`.
