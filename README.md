# Aurefin

A fast, lightweight, **Material 3 Expressive** native desktop client for **Jellyfin**, built with **Kotlin Compose Multiplatform (Skiko Direct3D)** and **`libmpv`**.

Natively supports **Windows x64**, **Windows ARM64**, **Android**, and **Android TV** with hardware-accelerated playback, local-first SQLite caching, and built-in **English / 简体中文 / 日本語** UI localization.

---

## Screenshots

| Library (Dark · 120Hz Virtual Grid) | Player (M3E OSD · Expressive Seek Bar · Skip Intro) |
| :---: | :---: |
| ![Library Dark](./docs/screenshots/library-dark.png) | ![Player OSD Dark](./docs/screenshots/player-osd-dark.png) |

| Settings (Appearance · 简体中文 / English / 日本語) | Multi-Endpoint Server Routing (Light · Auto-Failover) |
| :---: | :---: |
| ![Settings General Dark](./docs/screenshots/settings-general-dark.png) | ![Settings Server Light](./docs/screenshots/settings-server-light.png) |

---

## Highlights

- **Native `libmpv` Hardware Playback**: Zero-copy `vo=gpu-next` + `gpu-api=d3d11` + `hwdec=d3d11va` video output with native HDR10 passthrough, automatic D3D11VA codec capability negotiation, and Material 3 Expressive OSD (synchronized transparent overlay + native ASS OSD rendering).
- **120Hz Material 3 Expressive UI**: Powered by Skiko Direct3D 12, expressive spring physics, dynamic HCT detail-page color theming, and Windows 11 native dark titlebar.
- **Instant Local-First Startup**: SQLDelight (SQLite + Kotlin Flow) stale-while-revalidate caching, slim Jellyfin field queries, and bounded Coil 3 WebP thumbnail caching on tuned G1GC.
- **Windows Native Integration**:
  - **System Media Transport Controls (SMTC)**: Pure JNA WinRT COM integration (x64 & ARM64, no extra native DLL) supporting hardware media keys, Bluetooth headsets, poster artwork, and timeline scrubbing.
  - **MediaSegments & Auto-Next**: Intro/Outro markers on the seek bar, floating one-click skip (`Enter`), persistent auto-skip toggles, and 5-second next-episode countdown.
  - **Multi-Endpoint Failover**: Priority-ordered LAN / VPN / Public server URLs with automatic failover, OS network-change recovery, and one-click latency probing.
  - **Multi-Language & Adaptive Input**: Instant switching between **简体中文**, **English**, and **日本語**, system/dark/light themes, reduced-motion mode, and Windows 11 tablet touch gestures.
- **Dual-Arch Releases & In-App Updates**: Standalone Windows x64 & ARM64 Inno Setup `.exe` installers with SHA-256 verification and in-app update checking.

---

## Installation

Download the latest **Windows x64**, **Windows ARM64**, **Android**, or **Android TV** artifacts from [GitHub Releases](https://github.com/reona-ou/Aurefin/releases).

- **Windows EXE Installer (Inno Setup)**: Bundles a trimmed JDK 25 runtime and matching-architecture `libmpv-2.dll` — per-user install by default, ready to run out of the box.
- **Android / Android TV APK**: Sideload the matching ABI APK (`arm64-v8a` / `armeabi-v7a`) or `universal` APK.

---

## Keyboard & Mouse Shortcuts (Player)

| Shortcut | Action |
| :--- | :--- |
| `Space` / `K` / Right-Click | Play / Pause |
| `←` / `→` (`J` / `L`) | Seek ±10s (`Ctrl` ±5s · `Shift` ±30s) |
| `↑` / `↓` / Mouse Wheel | Volume ±5% |
| `M` | Mute / Unmute |
| `F` / `F11` / Double-Click / Middle-Click | Toggle Fullscreen |
| `[` / `]` / `Backspace` | Adjust Speed / Reset 1.0x |
| `A` / `S` | Audio & Subtitle Drawer |
| `C` / `V` | Cycle / Toggle Subtitles |
| `N` / `P` (`PgDn` / `PgUp`) | Next / Previous Episode |
| `Enter` / `Tab` | Skip Intro/Outro or Play Next Episode |
| `I` | Playback Diagnostics Overlay |
| `H` / `?` | Shortcuts Help |
| `Esc` | Close Panel → Exit Fullscreen → Back |

---

## Build from Source

Prerequisites: **JDK 21 / 25** (Microsoft Build of OpenJDK recommended), `libmpv-2.dll` placed under `native-libs/win-x64/` or `native-libs/win-arm64/`, and **Inno Setup 6** (`winget install JRSoftware.InnoSetup`) when building the `.exe` installer.

```powershell
# Run desktop app locally
.\gradlew.bat :app-desktop:run

# Run full unit test suite
.\gradlew.bat test

# Package Windows x64 Inno Setup .exe installer and Android TV APKs with SHA256SUMS.txt
.\scripts\package-release.ps1 -Version 0.4.1 -VersionCode 7 -TargetArch x64 -IncludeAndroidTv

# Cross-build Windows ARM64 Inno Setup .exe installer from an x64 host (requires ARM64 JDK 25)
.\scripts\package-release.ps1 -Version 0.4.1 -VersionCode 7 -TargetArch arm64 -Arm64JdkPath "<path-to-jdk25-win-arm64>"

# Build Android phone/tablet APK
.\gradlew.bat --no-daemon --no-parallel :app-android:assembleRelease -PaurefinVersion=0.4.1 -PaurefinVersionCode=7
```

---

## License & Third-Party Notices

- Released under the [MIT License](./LICENSE).
- Bundled font licenses are documented in [licenses/FONT_LICENSES.md](./licenses/FONT_LICENSES.md).
