# Security & Privacy Policy

## Local-First Privacy
- **Smart Pulse** recommendation history (app launch frequency, time-of-day affinity, Markov transitions) is stored strictly on-device in private `SharedPreferences`. Nothing is uploaded or tracked.
- **No analytics, no ads, no accounts, no telemetry.**

## Network Behavior
- **Flow TV live wallpapers:** Fetched over **HTTPS only** (`https://labs.google/flow/tv/...` and `https://storage.googleapis.com/...`). URLs are checked in code to enforce `https://`.
- **Home Assistant integration:** Optional. Connects directly over your LAN to the URL you configure (e.g., `http://homeassistant.local:8123` or `https://...`) using a Long-Lived Access Token stored only inside private app storage. `android:networkSecurityConfig` allows cleartext HTTP solely because local Home Assistant LAN IP addresses cannot be enumerated statically at build time.
- **No embedded credentials or videos:** Releases contain zero bundled media files and zero hardcoded servers or tokens.

## Reporting Issues
If you discover a security vulnerability, please open a private security advisory on GitHub instead of posting live tokens or device credentials publicly.
