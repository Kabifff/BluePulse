# Blue Pulse

**2.4 GHz Spectrum & Bluetooth Diagnostic Tool** for Android and Windows.

Blue Pulse listens to the Bluetooth traffic around you, rates how crowded the 2.4 GHz band is, finds lost devices with a direction pointer, decodes beacons and raw advertising packets, talks to GATT services and serial devices, and warns you about item trackers that seem to be following you. On Android it also manages your paired devices and their audio, keeps a connection history, and turns the phone into a Bluetooth keyboard and remote.

Copyright © 2026 Christopher Ferguson — free software under the [GNU GPL v3.0 or later](LICENSE).

## Downloads

Get the latest files from the [Releases](../../releases) page.

| Platform | File | Notes |
|---|---|---|
| Android 8.0+ | `BluePulse-<version>.apk` (+ `.sha256`) | Sideload; allow "Install unknown apps" for your browser or file manager. Can update itself if you turn on **Settings › Updates** |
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
| "Left behind" alert when a favorite drops out of range while scanning | ✓ | |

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

### Trackers

| | Android | Windows |
|---|:-:|:-:|
| Detects Apple Find My, Samsung SmartTag and Tile trackers | ✓ | ✓ |
| One-tap manual tracker scan | ✓ | ✓ (Trackers-only filter) |
| "Following you" alert: seen for ~10 minutes, or at 3 different places | ✓ | |
| Tracker history saved on the device, with places to open in Maps | ✓ | |
| Play a sound on a tracker so you can find it (when the tracker allows it) | ✓ | |
| Find (direction arrow) and Ring buttons on every tracker in the Trackers tab | ✓ | |
| Finder keeps following a tracker when it changes its Bluetooth address | ✓ | |
| My trackers: save your own Tile (wallet, keys…) and find it with the arrow | ✓ | |

### Connecting (GATT)

| | Android | Windows |
|---|:-:|:-:|
| Services, characteristics and descriptors with readable names | ✓ | ✓ |
| Read, write (hex or text), notifications and indications with a live log | ✓ | ✓ |
| Values shown decoded: battery, heart rate, temperature, humidity, pressure, device info, PnP ID… | ✓ | ✓ |
| Device summary read automatically (maker, model, firmware, battery, low-battery warning) | ✓ | ✓ |
| Larger MTU negotiated automatically | ✓ | (Windows decides) |
| Serial terminal for Nordic UART, HM-10 and Microchip UART devices | ✓ | ✓ |
| Classic Bluetooth serial terminal (SPP) for HC-05/06, ESP32, OBD-II | ✓ | |
| Terminal macros (6 buttons, auto-repeat), hex send/view, timestamps, echo, share log | ✓ | |
| Serial plotter (graphs numbers the device sends) | ✓ | |
| Pair (bond) a device, list paired devices | ✓ | |
| Auto-reconnect if the link drops | ✓ | |

### Paired devices and audio (Android)

| | Android | Windows |
|---|:-:|:-:|
| Paired devices with live connection state, connected profiles and battery % | ✓ | |
| Audio codec in use (SBC, AAC, aptX, LDAC, LC3…) with sample rate and bit depth | ✓ | |
| Connect / disconnect audio, unpair (where the phone allows it) | ✓ | |
| Per-device media volume and "press play" when a device connects, even with the app closed | ✓ | |
| Connection history: when each device connected or dropped, and where it last disconnected | ✓ | |

### Tools (Android)

| | Android | Windows |
|---|:-:|:-:|
| Phone as Bluetooth keyboard, touchpad, media remote and slide clicker (Android 9+) | ✓ | |
| Send any file over Bluetooth; share Blue Pulse's installer over Bluetooth | ✓ | |
| Make the phone discoverable | ✓ | |
| Bluetooth chip info: Bluetooth 5 PHYs, extended advertising, LE Audio / Auracast, estimated version | ✓ | |
| Quick Settings tile to start or stop monitoring | ✓ | |

See [docs/BLUETOOTH_APP_RESEARCH.md](docs/BLUETOOTH_APP_RESEARCH.md) for the 50 apps these features came from.

### Broadcasting (Android)

Turn the phone into a test device: a connectable peripheral, or an iBeacon, AltBeacon, Eddystone-UID or Eddystone-URL beacon.

### Updates (Android, GitHub build)

Off by default. Turn on **Settings › Updates › Updates from GitHub** and Blue Pulse checks this repository's latest release once a day, and whenever you tap **Check now**. When there's a newer version it shows what's new. Then:

1. **Download** fetches `BluePulse-<version>.apk` over HTTPS from GitHub only.
2. Blue Pulse checks that the file is Blue Pulse, that it's newer, and that it's signed with the same key as the installed app. If the release has a `SHA256SUMS.txt` (or a `.sha256` file), it checks that too.
3. **Install** hands the file to Android's installer, which asks you to confirm. The first time, Android also asks you to allow "Install unknown apps" for Blue Pulse. Your settings and history are kept.

With updates off, the app never goes online. The store build (F-Droid and Google Play) doesn't include the updater at all; the store updates it.

## How the direction pointer works

Phones can't measure the angle a Bluetooth signal arrives from, but your body can help. Held against your chest, the phone hears a device a few dB weaker when you face away from it, because your body is in the way. This is the "body fade" trick radio fox hunters use. Tap **Start sweep** and turn slowly in a full circle. Blue Pulse records the signal for every direction you face, smooths it, and points the arrow at the strongest direction. The arrow's color shows confidence (green strong, amber fair, orange weak). Walk a few steps that way and sweep again; the signal gets clearer as you close in.

### Finding a Tile (or any tracker)

Open **Trackers**, then tap **Find (arrow)** on the tracker. Sweep in a circle as described above and walk where the arrow points. The audio finder beeps faster as you get closer. **Ring** sends the industry-standard "play sound" command for unwanted trackers. Many trackers only accept it when they're away from their owner. Tiles normally ring only for their owner's Tile account, so an unknown Tile may stay silent. In that case, the arrow and the audio finder are the way to find it. If it's your own Tile, you can also ring it from the Tile app.

Trackers change their Bluetooth address now and then for privacy. If the tracker goes quiet and the same kind of tracker appears at a similar signal strength, the finder switches to the new address and tells you.

### Finding your own Tile (your wallet, keys…)

1. Hold your Tile against the phone, open **Trackers** and tap **Scan for trackers now**. The tracker with the strongest signal gets a **Closest** badge.
2. Tap **This is mine** on it and give it a name, like "Wallet".
3. From then on it's listed under **My trackers**, with when and where it was last seen. Tap **Find (arrow)** to walk to it.

Your own trackers don't raise "following you" alerts, and the left-behind alert (Settings) tells you if one drops out of range while you're scanning. Tiles keep the same Bluetooth address, so Blue Pulse recognizes yours every time.

A Tile that's connected to the Tile app on this phone may stop advertising, so the scanner can't hear it. For saved devices the finder then reads the signal over a direct Bluetooth connection, sharing the Tile app's connection when there is one, so the arrow keeps working. Ringing your own Tile needs the key that only the Tile app has. If the Tile app is installed, **Ring in Tile app** opens it so you can ring the Tile there, then come back to the arrow.

## Building from source

### Android

Requirements: JDK 17+, Android SDK 35 (Android Studio installs both).

```
./gradlew test assembleGithubRelease      # sideload APK with the opt-in updater
./gradlew assembleStoreRelease            # F-Droid / store APK (no updater, no internet permission)
./gradlew bundleStoreRelease              # App Bundle for Google Play (same store build)
```

The APK lands in `app/build/outputs/apk/github/release/`, the store APK in `app/build/outputs/apk/store/release/`, the bundle in `app/build/outputs/bundle/storeRelease/`. To sign releases, create `keystore.properties` in the project root (never commit it):

```
storeFile=/path/to/bluepulse-release.jks
storePassword=…
keyAlias=bluepulse
keyPassword=…
```

Without it, the release builds come out unsigned (`app-github-release-unsigned.apk`, `app-store-release-unsigned.apk`); F-Droid wants the unsigned store build. For a build to install yourself, use `./gradlew assembleGithubDebug` or `assembleStoreDebug`. Keep the same release key for every update, or Android will refuse to install the new version over the old one. That includes in-app updates: Blue Pulse refuses an update signed with a different key, so a `-test.apk` debug build from CI can't update a release install (and the updater ignores those files).

### Windows

Requirements: Python 3.12 (64-bit) and, for the installer, [NSIS 3](https://nsis.sourceforge.io).

```
cd bluepulse_windows
build_windows.bat
```

This builds `dist\BluePulse\` (installed version), `dist\BluePulse-Portable.exe`, and the installer in `dist\`. To run from source instead: `pip install -r requirements.txt` then `python bluepulse_desktop.py`.

### GitHub Actions

`.github/workflows/android.yml` runs the tests on every push, builds `BluePulse-<version>.apk` (the GitHub build), and checks that the store build F-Droid makes has no Google Play services code and no updater. If these repository secrets exist, the APK is release-signed:

- `BLUEPULSE_KEYSTORE_BASE64` — the `.jks` file, base64-encoded
- `BLUEPULSE_KEYSTORE_PASSWORD`, `BLUEPULSE_KEY_ALIAS`, `BLUEPULSE_KEY_PASSWORD`

`.github/workflows/windows.yml` builds the installer and the portable EXE on a Windows runner.

`.github/workflows/release.yml` publishes a release when `versionName` in `app/build.gradle.kts` changes on `main`: it tags the commit `v<version>`, builds the APK (release-signed if the secrets above exist, otherwise a `-test.apk` debug build) and the Windows files, and attaches them all with a `SHA256SUMS.txt`. Installed GitHub builds with updates turned on then offer it; the updater checks the APK against `SHA256SUMS.txt`. Bump `versionCode` along with `versionName`.

### F-Droid

The Android app meets F-Droid's rules: it's GPL-3.0, uses only free libraries from Google's and Maven Central's repositories, has no Google Play services or tracking, and builds unsigned so F-Droid can sign it. The store text and icon are in `fastlane/metadata/android/en-US/`, and the build recipe is `store/fdroid/com.stpaulmesh.bluepulse.yml`. See `store/RELEASING.md` for releasing and for submitting to F-Droid.

## Project layout

```
app/                         Android app (Kotlin + Jetpack Compose)
  src/main/java/com/stpaulmesh/bluepulse/
    data/        scanner, GATT client, SPP serial, paired devices, favorites, tracker and connection history
    domain/      interference analyzer, direction finder, tracker detector, names
    decoder/     advertising packets, beacons, GATT values
    advertiser/  virtual peripheral and beacon broadcaster
    hid/         phone-as-keyboard/mouse (HID device profile)
    service/     foreground scan service, alerts, connection receiver, Quick Settings tile
    audio/       audio finder tone
    export/      CSV export
    widget/      home-screen widget
    ui/          screens and theme
bluepulse_windows/           Windows app (Python + CustomTkinter + Bleak)
  bluepulse_desktop.py       app
  bluepulse_ble.py           names, beacons and value decoding
  build_windows.bat
  installer/bluepulse.nsi
shared/bluetooth_names.json  company, service and characteristic names used by both apps
```

## Notes

- Android 12+ asks for "Nearby devices". Allowing Location as well lets Android report beacons and trackers it otherwise hides, and lets Blue Pulse remember where favorites and trackers were seen. Android 11 and older need Location turned on to return any Bluetooth scan results.
- Connection history and per-device volume rules work through Android's connect/disconnect broadcasts, so they keep working when Blue Pulse is closed.
- Some device-manager actions (connect audio, unpair, battery, codec) use Android calls that not every phone allows apps to make. Blue Pulse tells you when a phone refuses and points you to Bluetooth settings.
- The GitHub build only goes online if you turn on updates, and then only to github.com. The store build (F-Droid / Google Play) has no internet permission at all.
- Location is only taken from Android's last known fix; Blue Pulse never turns on GPS by itself, and none of your scan, location or device data ever leaves the phone.
- Distance is a rough estimate from signal strength (assumes −59 dBm at 1 m). Walls, bodies and antennas change it a lot.
- Tracker alerts are a helpful hint, not a guarantee: trackers that change their address often can slip past.
