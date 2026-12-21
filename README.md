# Blue Pulse

**2.4 GHz Spectrum & Bluetooth Diagnostic Tool** for Android and Windows.

Blue Pulse listens to the Bluetooth traffic around you, rates how crowded the 2.4 GHz band is, shows what's interfering with Bluetooth and how to fix it, finds lost devices with a direction pointer, decodes beacons and raw advertising packets, talks to GATT services and serial-over-BLE devices, and warns you about item trackers that seem to be following you.

Copyright © 2026 Christopher Ferguson — free software under the [GNU GPL v3.0 or later](LICENSE).

## Downloads

Get the latest files from the [Releases](../../releases) page.

| Platform | File | Notes |
|---|---|---|
| Android 8.0+ | `BluePulse-<version>.apk` | Sideload; allow "Install unknown apps" for your browser or file manager |
| Windows 10/11 (64-bit) | `BluePulse-Setup-<version>.exe` | Installs to Program Files, adds Start menu and optional desktop shortcuts |
| Windows portable | `BluePulse-Portable-<version>.exe` | No install. Keeps its settings and logs in `BluePulse_Data\` next to the EXE, so it runs off a USB drive |

The Windows files aren't code-signed yet, so SmartScreen may say "Windows protected your PC". Click **More info → Run anyway**.

## Features

### Finding devices

| | Android | Windows |
|---|:-:|:-:|
| **Direction pointer** — hold the phone against your chest, turn in a circle, and the arrow points at the strongest signal | ✓ | |
| Warmer / colder indicator and rough distance | ✓ | ✓ |
| Live signal graph | ✓ | ✓ |
| Proximity radar | ✓ | |
| Audio finder (beeps higher as you get closer) | ✓ | ✓ |
| Favorites with your own names ("Car keys") | ✓ | ✓ |
| Last-seen time and location of favorites, open in Maps | ✓ | |
| Alert when a favorite comes back in range, or when any new device appears | ✓ | ✓ |

### Scanning

| | Android | Windows |
|---|:-:|:-:|
| Live Bluetooth LE scan with RSSI, distance, first/last seen and times seen | ✓ | ✓ |
| Classic Bluetooth discovery (headsets, speakers, cars, PCs) | ✓ | |
| Spectrum health rating (LOW / MEDIUM / HIGH / SEVERE) with guidance | ✓ | ✓ |
| Filters: name/MAC/maker search, minimum signal, favorites, trackers, beacons, named, hide trusted | ✓ | ✓ |
| Sort by signal, name, last seen or first seen | ✓ | ✓ |
| Maker names from Bluetooth company IDs, names for standard services | ✓ | ✓ |
| Advertising interval estimate | ✓ | ✓ |
| Packet decoder (flags, Tx power, appearance, company, service UUIDs, raw hex) | ✓ | ✓ |
| Beacon decoding: iBeacon, AltBeacon, Eddystone-UID / URL / TLM | ✓ | ✓ |
| Trusted devices excluded from the interference rating | ✓ | ✓ |
| CSV export | ✓ (share sheet) | ✓ |
| Background monitoring with notification, home-screen widget | ✓ | |

### Interference

On Android it's the **Noise** tab; on Windows, the **Interference** tab next to Finder.

| | Android | Windows |
|---|:-:|:-:|
| Ranked list of what's disturbing Bluetooth: nearby Wi-Fi networks, your own Wi-Fi connection, busy Bluetooth devices and crowds | ✓ | ✓ |
| Map of the 2.4 GHz band showing which Wi-Fi networks sit on top of Bluetooth, and the quietest channel for your router | ✓ | ✓ |
| Step-by-step fixes for each source, with buttons for Wi-Fi settings, your router's settings page, and "Mark as mine" | ✓ | ✓ |
| Find any source: direction pointer for Bluetooth devices and Wi-Fi routers | ✓ | Warmer / colder |
| Spots reception drops caused by things no scan can see (microwave ovens, USB 3 gear, wireless cameras) | ✓ | ✓ |
| Reception meter for hunting those down | ✓ | ✓ (separate window) |

### Trackers

| | Android | Windows |
|---|:-:|:-:|
| Detects Apple Find My, Samsung SmartTag and Tile trackers | ✓ | ✓ |
| One-tap manual tracker scan | ✓ | ✓ (Trackers-only filter) |
| "Following you" alert: seen for ~10 minutes, or at 3 different places | ✓ | |
| Tracker history saved on the device, with places to open in Maps | ✓ | |

### Connecting (GATT)

| | Android | Windows |
|---|:-:|:-:|
| Services, characteristics and descriptors with readable names | ✓ | ✓ |
| Read, write (hex or text), notifications and indications with a live log | ✓ | ✓ |
| Values shown decoded: battery, heart rate, temperature, humidity, pressure, device info, PnP ID… | ✓ | ✓ |
| Device summary read automatically (maker, model, firmware, battery, low-battery warning) | ✓ | ✓ |
| Larger MTU negotiated automatically | ✓ | (Windows decides) |
| Serial terminal for Nordic UART, HM-10 and Microchip UART devices | ✓ | ✓ |
| Serial plotter (graphs numbers the device sends) | ✓ | |
| Pair (bond) a device, list paired devices | ✓ | |
| Auto-reconnect if the link drops | ✓ | |

### Broadcasting (Android)

Turn the phone into a test device: a connectable peripheral, or an iBeacon, AltBeacon, Eddystone-UID or Eddystone-URL beacon.

## How the direction pointer works

Phones can't measure the angle a Bluetooth signal arrives from, but your body can help. Held against your chest, the phone hears a device a few dB weaker when you face away from it, because your body is in the way. This is the "body fade" trick radio fox hunters use. Tap **Start sweep** and turn slowly in a full circle. Blue Pulse records the signal for every direction you face, smooths it, and points the arrow at the strongest direction. The arrow's color shows confidence (green strong, amber fair, orange weak). Walk a few steps that way and sweep again; the signal gets clearer as you close in.

## How the interference finder works

Phones and PCs can't measure raw radio energy, so Blue Pulse works from what their Bluetooth and Wi-Fi radios do report, and ranks each likely source from 0 to 100:

- **Wi-Fi networks on 2.4 GHz** are the usual culprit. A network scores higher the stronger it is, the wider its channel (a 40 MHz channel covers about half the band Bluetooth hops across) and the busier it says it is (many routers announce how much of the time their channel is in use). Networks on 5 and 6 GHz don't affect Bluetooth and are left out. Blue Pulse also works out which of channels 1, 6 and 11 is quietest for your own router.
- **Your own Wi-Fi connection** gets its own entry when it's on 2.4 GHz, because Wi-Fi and Bluetooth usually share one radio chip and antenna and take turns. If your router's 5 GHz network is in range, Blue Pulse names it.
- **Bluetooth devices** score by signal strength and how often they transmit. One device only uses a sliver of airtime, so on its own it never ranks above medium; a large crowd gets its own entry, since it mainly slows down finding and pairing.
- **Things no scan can see.** Microwave ovens, USB 3 ports and drives, and wireless cameras don't show up in any scan. But while one runs, the radio suddenly hears far fewer packets from devices that are still there. Blue Pulse counts packets every second and flags drops of more than half that last 3 seconds or more, as long as the same devices are heard again afterwards (so they didn't just leave) and the packets that did get through weren't much weaker (so you didn't just walk away). The reception meter then lets you hunt the culprit: switch on a suspect and carry the phone or laptop toward it; reception gets worse the closer you get.

Every source has a **Find** button (the same direction pointer and warmer/colder finder used for lost devices, which now also tracks Wi-Fi routers) and numbered fixes.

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

Without it, the release build comes out unsigned (`app-release-unsigned.apk`), which is what F-Droid needs; for a build to install yourself, use `./gradlew assembleDebug`. Keep the same release key for every update, or Android will refuse to install the new version over the old one.

### Windows

Requirements: Python 3.12 (64-bit) and, for the installer, [NSIS 3](https://nsis.sourceforge.io).

Tests (they run on any computer): `cd bluepulse_windows` then `python -m unittest discover tests`. The build script runs them first.

```
cd bluepulse_windows
build_windows.bat
```

This builds `dist\BluePulse\` (installed version), `dist\BluePulse-Portable.exe`, and the installer in `dist\`. To run from source instead: `pip install -r requirements.txt` then `python bluepulse_desktop.py`.

### GitHub Actions

`.github/workflows/android.yml` runs the tests and builds the APK on every push. If these repository secrets exist, the APK is release-signed:

- `BLUEPULSE_KEYSTORE_BASE64` — the `.jks` file, base64-encoded
- `BLUEPULSE_KEYSTORE_PASSWORD`, `BLUEPULSE_KEY_ALIAS`, `BLUEPULSE_KEY_PASSWORD`

`.github/workflows/windows.yml` builds the installer and the portable EXE on a Windows runner.

`.github/workflows/release.yml` publishes a release when `versionName` in `app/build.gradle.kts` changes on `main`: it tags the commit `v<version>`, builds the APK (release-signed if the secrets above exist, otherwise a `-test.apk` debug build) and the Windows files, and attaches them all with a `SHA256SUMS.txt`.

### F-Droid

The Android app meets F-Droid's rules: it's GPL-3.0, uses only free libraries from Google's and Maven Central's repositories, has no Google Play services or tracking, and builds unsigned so F-Droid can sign it. The store text and icon are in `fastlane/metadata/android/en-US/`, and the build recipe is `store/fdroid/com.stpaulmesh.bluepulse.yml`. See `store/RELEASING.md` for releasing and for submitting to F-Droid.

## Project layout

```
app/                         Android app (Kotlin + Jetpack Compose)
  src/main/java/com/stpaulmesh/bluepulse/
    data/        Bluetooth and Wi-Fi scanners, GATT client, favorites, tracker history
    domain/      interference analyzer and sources, direction finder, tracker detector, names
    decoder/     advertising packets, beacons, GATT values
    advertiser/  virtual peripheral and beacon broadcaster
    service/     foreground scan service, alerts
    audio/       audio finder tone
    export/      CSV export
    widget/      home-screen widget
    ui/          screens and theme
bluepulse_windows/           Windows app (Python + CustomTkinter + Bleak)
  bluepulse_desktop.py       app
  bluepulse_ble.py           names, beacons and value decoding
  bluepulse_interference.py  interference sources (same rules as the Android app) and netsh parsing
  tests/                     tests for the interference rules
  build_windows.bat
  installer/bluepulse.nsi
shared/bluetooth_names.json  company, service and characteristic names used by both apps
```

## Notes

- Android 12+ asks for "Nearby devices". Allowing Location as well lets Android report beacons and trackers it otherwise hides, and lets Blue Pulse remember where favorites and trackers were seen. Android 11 and older need Location turned on to return any Bluetooth scan results.
- Android only lists nearby Wi-Fi networks to apps allowed to use Location, and only while Location is on, so the Interference screen asks for it. Windows 11 24H2 and later likewise need Location services turned on (Settings › Privacy & security › Location, including "Let desktop apps access your location") before they list Wi-Fi networks. Blue Pulse doesn't use either to find where you are.
- Android allows apps four Wi-Fi scans every two minutes, so finding a Wi-Fi router other than the one you're connected to updates slowly. Turning off Developer options › Wi-Fi scan throttling makes it live.
- Location is only taken from Android's last known fix; Blue Pulse never turns on GPS by itself, and nothing leaves your device.
- Distance is a rough estimate from signal strength (assumes −59 dBm at 1 m). Walls, bodies and antennas change it a lot.
- Tracker alerts are a helpful hint, not a guarantee: trackers that change their address often can slip past.
