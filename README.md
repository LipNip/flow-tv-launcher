<div align="center">
  <img src="docs/assets/icon.png" width="112" height="112" alt="Flow TV Launcher icon" style="border-radius: 26px;" />

  # Flow TV Launcher

  **A lightweight, ad-free Apple TV (tvOS Liquid Glass) home screen launcher for Android TV 9+ projectors & boxes — with live Google Flow TV video streams, real-time Home Assistant room telemetry, and an on-device Smart Pulse shelf.**

  [![Release](https://img.shields.io/github/v/release/LipNip/flow-tv-launcher?style=flat-square&color=38bdf8)](https://github.com/LipNip/flow-tv-launcher/releases/latest)
  [![Android](https://img.shields.io/badge/Android_TV-7.0%2B_(API_24)-34d399?style=flat-square&logo=android&logoColor=white)](https://github.com/LipNip/flow-tv-launcher/releases/latest)
  [![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-8b5cf6?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
  [![License](https://img.shields.io/github/license/LipNip/flow-tv-launcher?style=flat-square)](LICENSE)

  [**Download APK**](https://github.com/LipNip/flow-tv-launcher/releases/latest) · [**Features**](#-features) · [**Screenshots**](#-screenshots) · [**Install**](#-installation) · [**Home Assistant**](#-home-assistant-integration) · [**🇺🇦 Українська**](README_UA.md)
</div>

---

> **Note:** Flow TV Launcher is an **Android TV home screen replacement (APK)** — not a firmware/OS image. It runs safely on top of your existing Android TV 9+ system, preserving all hardware drivers (auto-focus, keystone correction, HDMI, Bluetooth, Wi-Fi), and can be rolled back in seconds.

## ✨ Features

- **Live Google Flow TV Backgrounds (Zero Bundled Videos)**
  Streams original H.264 MP4 clips directly over HTTPS from `labs.google/flow/tv/channels` (**48 channels**, ~20+ clips per channel) using a **single Media3 ExoPlayer instance** with snapshot crossfades — engineered to stay buttery smooth on 2 GB RAM devices without black flashes. Supports **channel picker**, **Shuffle All**, **pause/next**, and **pure ambient mode**.
- **Liquid Glass Engine (Android 7.0+ Ready)**
  Adapted from `Kyant0/AndroidLiquidGlass` math: samples the live Flow TV video into a tiny `160×90` reusable buffer at ~9 fps with zero allocations, applies a fast separable frost blur + `1.5×` vibrancy boost, bends pixels through a GPU-accelerated `circleMap` vertex refraction mesh inside continuous-curvature squircles, adds dual-sided 45° Fresnel specular rims + subtle chromatic dispersion, and slides a damped spring capsule behind the active dock app. Toggle **Liquid / Lite** anytime in Control Center.
- **Automatic Brand-Color Tiles**
  Curated gradients for popular TV apps plus an on-device dominant-color extractor (`AppColorExtractor`) that samples each installed APK's real icon so every tile and dock glow harmonizes with its logo.
- **Smart Pulse Shelf (100% On-Device)**
  A 4-card contextual bottom row powered locally by:
  - 7-day exponentially decayed launch frequency
  - Smoothed 24-hour time-of-day affinity (without cluttering the screen with a clock)
  - Weekday vs. weekend weighting
  - Markov session transitions (*"what you usually open next after X"*)
  - Recent app continuity
  - Live Home Assistant room context (dark room, low/high humidity, pressure drop, temperature)
  - Mood-matched unseen Flow TV channel discovery
- **Real-Time Home Assistant Room Telemetry (Optional)**
  Displays live room **temperature, humidity, illuminance (lx), and atmospheric pressure (mmHg)** with **2 decimal places** via **WebSocket push (`state_changed`)** + 5-second REST fallback. Includes optional **auto-dimming for dark rooms**. No clock, no weather forecast, no Wi-Fi badge clutter.
- **YouTube Ad-Free Ready**
  Automatically prioritizes **[TizenTube Cobalt](https://github.com/reisxd/TizenTubeCobalt)** (or SmartTube, or official YouTube TV) on the YouTube dock slot. *(Not bundled in this repository; install from the official upstream repo.)*
- **Clean App Catalog & Projector Shortcuts**
  - Full-screen app grid with large centered icons and minimal pin indicator (`★`). Long-press `OK` or press `Menu` to pin/unpin up to 6 apps in the dock.
  - Built-in **HDMI input** shortcut and **Focus / Keystone** shortcut (tested with Amlogic/DroidLogic `com.droidlogic.keystone` on Wanbo T6 Max).
  - **Built-in Home Intercept Service** (`AccessibilityService`) for projectors whose firmware hardcodes the physical `HOME` button to the stock launcher.
  - **Safety hatch:** Long-press **Back** anytime to open Android System Settings.

## 📸 Screenshots

Captured directly from a **Wanbo T6 Max** (`1920×1080`, Android 9, 2 GB RAM):

| Home Screen (Live Flow TV + Smart Pulse) | Ambient Mode (Pure Flow TV) |
| :---: | :---: |
| ![Home Screen](docs/screenshots/home.png) | ![Ambient Mode](docs/screenshots/ambient.png) |

| Flow TV Channels (48 Live Channels) | All Apps (Auto Brand Colors) |
| :---: | :---: |
| ![Flow TV Channels](docs/screenshots/channels.png) | ![All Apps](docs/screenshots/apps.png) |

| Control Center | Home Assistant Live Climate |
| :---: | :---: |
| ![Control Center](docs/screenshots/control-center.png) | ![Home Assistant Climate](docs/screenshots/climate.png) |

## 📋 Compatibility

- **OS:** Android TV / Google TV / Fire OS 6+ / Android **7.0+ (API 24+)**
- **Devices:** Smart projectors (auto-detects keystone/focus optics), TV boxes/sticks, Android/Google TV sets, and landscape Android tablets (responsive `720p / 1080p / 4K` grids + touch support)
- **Languages:** Instant **English / Ukrainian** toggle in Control Center (auto-follows system locale)
- **Tested on:** **Wanbo T6 Max** (`armeabi-v7a`, Amlogic T972, 2 GB RAM, 1920×1080 @ 300 dpi) — `~130–165 MB` total PSS memory during active streaming
- **ABIs:** Pure Kotlin/JVM APK (no native `.so` bloat) — works on both `armeabi-v7a` and `arm64-v8a`
- **APK Size:** Lightweight, zero bundled videos (tiny 12 MB bounded thumbnail disk cache for the 48-channel picker)

## 🚀 Installation

### Option 1: Direct APK Sideload (Simplest)
1. Download the latest signed APK from [**Releases**](https://github.com/LipNip/flow-tv-launcher/releases/latest).
2. Sideload it via USB drive, File Manager+, or Downloader app.
3. Launch **Flow TV** and optionally enable **Flow TV · Home Intercept** under *Android Settings → Accessibility* if your remote's `HOME` button still opens the stock menu.

### Option 2: Automated ADB Setup (Windows PowerShell)
Enable **Developer Options → Network / ADB Debugging** on your TV/projector and find its IP address.

```powershell
# Safe test mode (leaves stock launcher untouched)
.\scripts\install_to_projector.ps1 -ProjectorIp 192.168.1.50 -ApkPath .\FlowTvLauncher-v1.1.0.apk -Mode TestOnly

# Replace HOME permanently (DISABLES stock launcher safely — never deletes it!)
.\scripts\install_to_projector.ps1 -ProjectorIp 192.168.1.50 -ApkPath .\FlowTvLauncher-v1.1.0.apk -Mode FullReplace
```

> The script automatically tries both port **`5555`** and **`3333`** (used by Wanbo T6 Max), saves your stock launcher package name(s) locally to `scripts/stock_launcher_backup.txt`, and supports one-command rollback.

### Option 3: macOS / Linux (Bash)
```bash
chmod +x scripts/install_to_projector.sh
./scripts/install_to_projector.sh 192.168.1.50 ./FlowTvLauncher-v1.1.0.apk TestOnly
```

### Rollback Anytime
```powershell
.\scripts\rollback_launcher.ps1 -ProjectorIp 192.168.1.50
```
Or manually via ADB:
```bash
adb shell pm enable --user 0 com.google.android.tvlauncher
adb shell pm enable --user 0 com.google.android.tungsten.setupwraith
```

### Optional: Ad-Free YouTube (TizenTube Cobalt)
Flow TV Launcher does **not** bundle any third-party streaming APKs. If you want an ad-free YouTube TV UI, install **[TizenTube Cobalt](https://github.com/reisxd/TizenTubeCobalt/releases/latest)** directly from the official GitHub repo (or run `.\scripts\install_tizentube.ps1 -ProjectorIp 192.168.1.50`). Flow TV automatically detects and links it to the YouTube dock tile.

## 🏠 Home Assistant Integration

1. In Home Assistant, open **Profile → Security → Long-Lived Access Tokens → Create Token**.
2. Open the **climate capsule** (top-left on Flow TV) or **Control Center → Home Assistant**.
3. Enter your local server URL (e.g., `http://homeassistant.local:8123` or `http://192.168.x.x:8123`) and paste your token.
4. Edit all 4 entity IDs directly inside the Climate dialog on the TV (defaults: `sensor.temperature`, `sensor.humidity`, `sensor.illuminance`, `sensor.pressure`).

## 🛠️ Building from Source

Requirements: **JDK 17+**, **Android SDK 35** (minSdk 24), and **Gradle 8.10+**.

```bash
git clone https://github.com/LipNip/flow-tv-launcher.git
cd flow-tv-launcher

# Debug build
./gradlew :app:assembleDebug

# Signed release build (copy keystore.properties.example -> keystore.properties)
./gradlew :app:assembleRelease
```

You can also pass signing credentials via environment variables:
`FLOWTV_KEYSTORE_PATH`, `FLOWTV_KEYSTORE_PASSWORD`, `FLOWTV_KEY_ALIAS`, `FLOWTV_KEY_PASSWORD`.

## 🔒 Privacy & Security

- Zero ads, zero analytics, zero telemetry, zero external accounts.
- `Smart Pulse` learning data stays strictly on your device.
- Flow TV fetches playlists and MP4 streams strictly over **HTTPS**.
- See [SECURITY.md](SECURITY.md) for details.

## ⚠️ Disclaimers

- **Not a firmware/OS image:** Only installs as a standard Android TV home screen APK.
- **Third-party media:** Flow TV channels and clips belong to [Google Labs Flow TV](https://labs.google/flow/tv/channels) and are streamed directly from their public CDN; no media is redistributed in this repo.
- **TizenTube Cobalt / SmartTube:** Referenced as optional user-installed third-party apps and not distributed here.
- **MIT Licensed:** See [LICENSE](LICENSE).
