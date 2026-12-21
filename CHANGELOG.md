# Changelog

All notable changes to **Aura Player** are documented in this file.

## [1.6.0] - 2026-12-22

### Added
- **Dedicated Large-Screen Desktop Studio UI** for Windows & Linux:
  - Full-width floating Liquid Glass **Desktop Playback Dock** with 3-zone transport, precision horizontal scrubber, and real software PCM **Volume / Mute** control.
  - Collapsible right-hand **Stage & Up Next Queue** inspector panel with live 60 FPS PCM Visualizer, track technical metadata, inline Stage Mode switcher, and Scene Presets.
  - Multi-column **Desktop Library Table** (`#`, `TITLE`, `ALBUM`, `FORMAT`, `TIME`) with compact top filter bar, inline Play/Shuffle/Folder toolbar, and hover `+ Playlist` menu (replacing mobile bottom sheets and long-press flows).
  - Desktop **Playlists Grid** and **Playlist Detail** multi-column table with inline reorder controls and searchable song picker dialog.
  - 3-column **Desktop Settings Workspace** with left category navigation, center controls, and persistent right Live Visualizer Preview.
  - Quick scrollable **Playlists** links directly inside the macOS Tahoe floating Liquid Glass sidebar.
- **1-Click Linux Self-Update & Restart** in `DesktopAppUpdateManager`: automatically selects `.tar.gz` on user-writable Linux installs & non-Debian distros (Arch, Fedora, etc.) and safely swaps & relaunches the updated binary in place.

### Changed
- Replaced navy/neon defaults with a neutral studio charcoal dark palette (`#0E0E10`–`#27272C`), restrained album accent saturation, and tightened editorial typography with tabular numerals.
- Fixed GitHub Actions Desktop release upload race condition so `.sha256` checksums always match published archives.

## [1.5.1] - 2026-12-22

### Fixed
- Fixed Desktop (Linux & Windows) `file:/...` single-slash URI resolution in `DesktopPaths.uriOrPathToFile` so local tracks, watched folders, embedded cover art, and paths with spaces/special characters load and play cleanly without "Audio file not found" errors.
- Hardened Desktop audio output mixer selection (`AudioSystem.getSourceDataLine` with mixer fallback) for PipeWire/PulseAudio/ALSA on Linux and WASAPI/DirectSound on Windows.

## [1.5.0] - 2026-12-21

### Added
- **Multiplatform Windows & Linux Desktop Support** powered by Kotlin Multiplatform and Compose Multiplatform (`:shared`, `:app`, `:desktopApp`).
- Cross-platform Desktop audio engine using FFmpeg PCM decoding + Java Sound `SourceDataLine` (all 21 formats + WAV/AIFF fallback) with real-time 60 FPS PCM visualizer tapping and Skia SkSL GPU RGB Split shader.
- Cross-platform SQLite JDBC database, FFprobe metadata scanner, embedded/folder album art extractor, native OS file/folder dialogs (`zenity`/`kdialog` on Linux, native Swing L&F on Windows), and desktop keyboard shortcuts (`F11`, `Esc`, `Ctrl+Left/Right`).
- **Apple Liquid Glass Player UI** (iOS 26 floating capsule tab bar, macOS Tahoe floating sidebar, Regular Glass mini-player pill with concentric corner radii, and Clear Glass Now Playing control deck with calibrated dark scrim).
- Automated GitHub Actions CI pipelines building Linux (`.deb` + portable `.tar.gz`) and Windows (`.msi` + portable `.zip`) releases alongside Android APK.

## [1.4.0] - 2026-11-25

### Added
- Avee-inspired Scene Presets (Trap Nation, NCS Halo, Phonk RGB, Lo-Fi Wave, Inferno) available in both Settings and the Now Playing Look sheet.
- Blurred Album Art reactive background with bass-driven breathing zoom, OLED Black background mode, and Cinematic Vignette.
- Beat Camera Shake and GPU RGB Split (Chromatic Aberration via Android 13+ AGSL RuntimeShader) post-processing effects.
- Decoupled Ambient Particle Overlays (Bokeh, Embers, Starfield) layerable behind any visualizer, plus Additive Blend (`BlendMode.Plus`) glow and Sharp Bars vs Soft Bars styling.
- Two new Avee-style spectrum paths: Polygon Ring (`SidedPolygon`) and Spiral Vortex (`Spiral`).
- Configurable Frequency Window (`Lower Hz` and `Higher Hz`) in Beat & Audio Tuning.

### Changed
- Extended Aura Backup schema (backward-compatible with v1) to preserve Avee scene, post-FX, and frequency window settings.

## [1.3.0] - 2026-11-25

### Added
- Fire Ember particle visualizer with 5 directional modes (Up, Down, Left, Right, Radial) and dedicated Ember color preset.
- Beat & Audio Tuning controls: Beat Punch, Beat Sensitivity, Bass Boost, signed Audio Sync (-100 ms to +350 ms), and Quick Tuning Presets (Balanced, Punchy, Chill, Hyper).
- Quick Beat Preset selector and direct Custom Color Wheel picker inside the Now Playing Look sheet.
- Category-based Settings home with 4 focused visualizer sub-pages, per-category reset, live beat/BPM indicator, and confirmation dialog for Reset All.
- Signed release APK builds, GitHub Releases in-app updater, and bundled Changelog Wrapper viewer inside Settings.

### Fixed
- Tightened Media3 AudioTrack PCM buffer sizing and replaced wall-clock frame throttling with sample-accurate 60 Hz PCM hops so kick transients are no longer skipped or out of sync.
- Switched beat onset detection to a fast 1024-point FFT linear-magnitude kick flux detector with uncontaminated prior rolling baseline and improved 50 dB dynamic contrast.
- Redesigned Settings dropdown fields and popups to eliminate cramped labels and text wrapping.

### Changed
- Expanded Aura Backup schema (backward-compatible with v1) to preserve Fire Ember direction, custom visualizer colors, and beat tuning settings.

## [1.2.0] - 2026-11-18

### Added
- Multi-resolution FFT audio spectrum analyzer with dB-domain normalization, spectral flux beat detection, and temporal frame interpolation.
- Material 3 Expressive Now Playing controls with wavy progress scrubber, 5-second idle fullscreen mode, and cover art kick bounce.
- Line, Solid, and None fill modes across Ring, Bars, Wave, Mirror, and Pulse visualizers.
- Local JSON Aura Backup for playlists and visualizer settings.
