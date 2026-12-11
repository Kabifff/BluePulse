# Blue Pulse

**2.4 GHz Spectrum & Bluetooth LE Diagnostic Tool** for Android and Windows.

Blue Pulse listens to the Bluetooth LE traffic around you, rates how crowded the 2.4 GHz band is, decodes raw advertising packets, inspects GATT services, and warns you about item trackers that seem to be following you.

Copyright © 2026 Christopher Ferguson — free software under the [GNU GPL v3.0 or later](LICENSE).

## Downloads

| Platform | File | Notes |
|---|---|---|
| Android 8.0+ | `BluePulse-1.0.0.apk` | Sideload; allow "Install unknown apps" for your browser or file manager |
| Windows 10/11 (64-bit) | `BluePulse-Setup-1.0.0.exe` | Installs to Program Files, adds Start menu and optional desktop shortcuts |
| Windows portable | `BluePulse-Portable-1.0.0.exe` | No install. Keeps its settings and logs in `BluePulse_Data\` next to the EXE, so it runs off a USB drive |

The Windows files aren't code-signed yet, so SmartScreen may say "Windows protected your PC". Click **More info → Run anyway**.

## Features

| | Android | Windows |
|---|:-:|:-:|
| Live BLE scan with RSSI, estimated distance and last-seen time | ✓ | ✓ |
| Spectrum health rating (LOW / MEDIUM / HIGH / SEVERE) with guidance | ✓ | ✓ |
| Filter by name or MAC | ✓ | ✓ |
| Advertising packet decoder (flags, Tx power, company ID, service UUIDs, raw hex) | ✓ | ✓ |
| GATT inspector (services, characteristics, read values) | ✓ (read + write) | ✓ (read) |
| Trusted / whitelisted devices excluded from the interference rating | ✓ | ✓ |
| Tracker detection (Apple Find My, Samsung SmartTag, Tile) | ✓ + "following you" alerts | ✓ |
| Proximity radar and audio "Geiger counter" finder | ✓ | |
| Virtual beacon (phone advertises a test BLE peripheral) | ✓ | |
| Background monitoring with notification, home-screen widget | ✓ | |
| CSV export | ✓ (share sheet) | ✓ |
| Themes: System / Light / Dark / OLED black | ✓ | Dark / Light / OLED black |

## Building from source

### Android

Requirements: JDK 17+, Android SDK 35 (Android Studio installs both).

```
./gradlew test assembleRelease
```

The APK lands in `app/build/outputs/apk/release/`. To sign releases, create `keystore.properties` in the project root (never commit it):

```
storeFile=/path/to/bluepulse-release.jks
storePassword=…
keyAlias=bluepulse
keyPassword=…
```

Without it, the release build is signed with the debug key. Keep the same release key for every update, or Android will refuse to install the new version over the old one.

### Windows

Requirements: Python 3.12 (64-bit) and, for the installer, [NSIS 3](https://nsis.sourceforge.io).

```
cd bluepulse_windows
build_windows.bat
```

This builds `dist\BluePulse\` (installed version), `dist\BluePulse-Portable.exe`, and `dist\BluePulse-Setup-1.0.0.exe`. To run from source instead: `pip install -r requirements.txt` then `python bluepulse_desktop.py`.

### GitHub Actions

`.github/workflows/android.yml` runs the tests and builds the APK on every push. If these repository secrets exist, the APK is release-signed:

- `BLUEPULSE_KEYSTORE_BASE64` — the `.jks` file, base64-encoded
- `BLUEPULSE_KEYSTORE_PASSWORD`, `BLUEPULSE_KEY_ALIAS`, `BLUEPULSE_KEY_PASSWORD`

`.github/workflows/windows.yml` builds the installer and the portable EXE on a Windows runner.

## Project layout

```
app/                         Android app (Kotlin + Jetpack Compose)
  src/main/java/com/stpaulmesh/bluepulse/
    data/        scanner, GATT client, settings
    domain/      interference analyzer, tracker detector
    decoder/     advertising packet decoder
    advertiser/  virtual beacon
    service/     foreground scan service, alerts
    audio/       audio radar tone
    export/      CSV export
    widget/      home-screen widget
    ui/          screens and theme
bluepulse_windows/           Windows app (Python + CustomTkinter + Bleak)
  bluepulse_desktop.py
  build_windows.bat
  installer/bluepulse.nsi
```

## Notes

- Android 12+ asks for "Nearby devices". Allowing Location as well lets Android report beacons and trackers it otherwise hides. Android 11 and older need Location turned on to return any Bluetooth scan results.
- Distance is a rough estimate from signal strength (assumes −59 dBm at 1 m). Walls, bodies and antennas change it a lot.
- Tracker "following you" alerts trigger after a tracker keeps showing up for about 10 minutes. Trackers that rotate their address may not be caught, so treat it as a helpful hint, not a guarantee.
