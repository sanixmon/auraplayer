# Aura Player — Multiplatform Offline Local Music Player

Aura Player is an offline-only local music player for **Android, Windows, and Linux**, built with **Kotlin Multiplatform**, **Compose Multiplatform (Material 3)**, **DataStore**, and a real-time customizable PCM **Visualizer** with Avee-inspired post-FX.

---

## Multiplatform Architecture
- **`:shared`** (Kotlin Multiplatform + Compose Multiplatform):
  - Shared UI screens (`Library`, `Playlists`, `PlaylistDetail`, `NowPlaying`, `Settings`), adaptive navigation (`NavigationBar` / `NavigationRail` / two-pane docked Visualizer Deck), Material 3 theme + dynamic album color extractor, and all 8 real-time visualizer styles + post-FX.
  - Shared DSP (`AudioSpectrumAnalyzer`, `VisualizerBus`), domain models, `MusicRepository`, `PlaylistRepository`, `AuraBackupManager`, `VisualizerPreferencesDataSource`, and `AppUpdateManager`.
  - **Desktop (`desktopMain`)**: SQLite JDBC store, FFmpeg/ffprobe multi-format playback + metadata + embedded cover art extraction, Java Sound `SourceDataLine` low-latency output with real-time PCM visualizer tapping, Skia SkSL GPU RGB Split shader, and native OS file/folder pickers (GTK `zenity` / KDE `kdialog` on Linux, native Swing L&F on Windows).
- **`:app`** (Android):
  - Jetpack Media3 (`ExoPlayer` + `MediaSessionService` + bundled LGPL FFmpeg AAR), Room SQLite, SAF Watched Folders, AGSL RuntimeShader (Android 13+), and in-app APK updater.
- **`:desktopApp`** (Windows & Linux):
  - Compose Desktop window with dynamic resizing, keyboard shortcuts (`F11` fullscreen, `Esc` back/exit fullscreen, `Ctrl+Left/Right` previous/next track), and native packaging (`.msi`/`.zip` on Windows, `.deb`/`.tar.gz` on Linux).

---

## Domain & Architecture Documentation
- **Domain Glossary:** [`CONTEXT.md`](CONTEXT.md)
- **Architecture Decision Records:**
  - [`docs/adr/0001-in-process-pcm-visualizer.md`](docs/adr/0001-in-process-pcm-visualizer.md)
  - [`docs/adr/0002-surrogate-playlist-entries-and-unavailable-tracks.md`](docs/adr/0002-surrogate-playlist-entries-and-unavailable-tracks.md)
  - [`docs/adr/0003-lgpl-ffmpeg-ci-bundled-extension.md`](docs/adr/0003-lgpl-ffmpeg-ci-bundled-extension.md)

---

## Key Capabilities

### 1. 21 Offline Audio Formats
- **Android:** Hardware `MediaCodec` + bundled LGPL Media3 FFmpeg extension (`EXTENSION_RENDERER_MODE_ON`).
- **Windows & Linux:** System/bundled `ffmpeg` + `ffprobe` PCM decoding piped into `SourceDataLine` (with built-in WAV/AIFF fallback via JDK `AudioSystem`).
- **Lossless:** `FLAC`, `WAV`, `ALAC`, `APE`, `WavPack (WV)`, `TTA`
- **Lossy & Studio Containers:** `MP3`, `AAC`, `M4A`, `OGG`, `OPUS`, `WMA`, `Musepack (MPC)`, `AC3`, `E-AC3`, `DTS`, `WebM`, `MKA`, `AMR`, `MIDI`, `3GP`

### 2. Local Library & Watched Folders
- Automatically scans `MediaStore` (Android), `~/Music` / `XDG_MUSIC_DIR` (Linux), or `%USERPROFILE%\Music` (Windows), plus any user-added Watched Folders and imported files.
- [`TrackFingerprint`](shared/src/commonMain/kotlin/com/auraplayer/app/data/model/TrackFingerprint.kt) prevents duplicates and auto-relinks moved files across scans and Aura Backups.

### 3. Resilient Playlists & Local Aura Backup
- Surrogate `PlaylistEntry` slots allow duplicate tracks and survive missing/unmounted files (`Unavailable` state with **Relocate / Remove**).
- Drag-and-drop reordering and versioned local JSON backup/restore via [`AuraBackupManager`](shared/src/commonMain/kotlin/com/auraplayer/app/data/backup/AuraBackupManager.kt).

### 4. Real-Time In-Process PCM Visualizer & Avee Post-FX
- Multi-resolution FFT (`AudioSpectrumAnalyzer`) taps decoded PCM directly with zero microphone access.
- 8 visualizer styles (`Ring`, `Bars`, `Wave`, `Mirror`, `Pulse`, `Fire Ember`, `Polygon`, `Spiral`), 5 Avee scene presets, particle overlays, blurred cover art, Beat Camera Shake, and GPU Chromatic Aberration RGB Split (AGSL on Android 13+, SkSL on Windows & Linux).

---

## Running & Building Locally (JDK 17)

```bash
# Run Desktop app (Linux or Windows)
gradle :desktopApp:run

# Run Desktop unit tests (Windows & Linux)
gradle :shared:desktopTest :desktopApp:desktopTest

# Package native Desktop installer
gradle :desktopApp:packageDeb   # Linux .deb
gradle :desktopApp:packageMsi   # Windows .msi
gradle :desktopApp:createDistributable

# Run Android tests, lint, and APK build
gradle :shared:testDebugUnitTest :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

> **Desktop Note:** Install `ffmpeg` (available in PATH or set `AURA_FFMPEG_PATH`) on Windows/Linux for full 21-format decoding, rich tag probing, and embedded album art extraction.

---

## GitHub CI Pipelines
- [`.github/workflows/android-ci.yml`](.github/workflows/android-ci.yml): Builds & caches LGPL Media3 FFmpeg AAR, runs unit tests & Android Lint, builds signed `arm64-v8a` APK, and publishes to GitHub Releases.
- [`.github/workflows/desktop-ci.yml`](.github/workflows/desktop-ci.yml): Runs Desktop unit tests and builds native packages for **Linux** (`.deb` + portable `.tar.gz`) and **Windows** (`.msi` + portable `.zip`), uploading artifacts and attaching them to GitHub Releases.
