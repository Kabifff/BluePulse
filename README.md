# Blue Pulse

**2.4 GHz Spectrum & Bluetooth Diagnostic Tool** for Android and Windows.

Blue Pulse listens to the Bluetooth traffic around you, rates how crowded the 2.4 GHz band is, shows what's interfering with Bluetooth and how to fix it, finds lost devices with a direction pointer, decodes beacons and raw advertising packets, talks to GATT services and serial devices, and warns you about item trackers that seem to be following you. On Android it also manages your paired devices and their audio, keeps a connection history, and turns the phone into a Bluetooth keyboard and remote.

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
| Vibration finder (buzzes faster as you get closer) | ✓ | |
| Favorites with your own names ("Car keys") | ✓ | ✓ |
| Last-seen time and location of favorites, open in Maps | ✓ | |
| Alert when a favorite comes back in range, or when any new device appears | ✓ | ✓ |
| "Left behind" alert when a favorite drops out of range while scanning | ✓ | |
| Safe places (home, work) where the left-behind alert waits until you leave | ✓ | |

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
| Sensor readings without connecting: temperature, humidity, air quality and more from BTHome, RuuviTag, Govee and Xiaomi sensors | ✓ | |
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
| Before/after test: measure, change one thing, measure again, and see whether it helped | ✓ | |
| History: the busiest hours of the day and days of the week, from eight weeks of counts kept on the phone | ✓ | |

### Trackers

| | Android | Windows |
|---|:-:|:-:|
| Detects Apple Find My, Google Find Hub, Samsung SmartTag, Tile and generic key-finder tags | ✓ | ✓ |
| Rough battery level of nearby AirTags and other Find My items, with a low-battery note for your own | ✓ | ✓ |
| One-tap manual tracker scan | ✓ | ✓ (Trackers-only filter) |
| "Following you" alert: seen for ~10 minutes, or at 3 different places | ✓ | |
| Tracker history saved on the device, with places to open in Maps | ✓ | |
| Tracker report: when and where a tracker was heard, as a PDF for the police | ✓ | |
| Play a sound on a tracker so you can find it (when the tracker allows it) | ✓ | |
| Find (direction arrow) and Ring buttons on every tracker in the Trackers tab | ✓ | |
| Finder keeps following a tracker when it changes its Bluetooth address | ✓ | |
| My trackers: save your own Tile (wallet, keys…) and find it with the arrow | ✓ | |
| Ring your own Tiles from Blue Pulse after a one-time Tile sign-in (optional) | GitHub build | |
| Open your tracker in Find Hub, SmartThings, Tile or Life360 (when installed) | ✓ | |
| Key finders (iTag style): ring them, make them beep when you walk away, ring the phone from their button | ✓ | |
| Found a tracker? Tap it with an NFC phone to save its link, time and place, and open the maker's page for its serial number | ✓ | |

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
| Meshtastic: a node's battery and channel use, and every node it knows, with last heard, hops and signal | ✓ | |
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
| AirPods and Beats: each earbud's and the case's battery, charging and in-ear state, in a popup when they connect (even with the app closed) | ✓ | |
| Ear detection: pause when you take an earbud out, resume when it goes back in | ✓ | |
| Battery history of paired devices and AirPods, with drain rate, time left, charges and a low-battery alert | ✓ | |
| Auto-connect audio in your order of preference, with a wait per device, retries, and a Quick Settings tile | ✓ | |

### Tools (Android)

| | Android | Windows |
|---|:-:|:-:|
| Phone as Bluetooth keyboard, touchpad, media remote and slide clicker (Android 9+) | ✓ | |
| Remote types correctly on US, UK, German, French, Spanish and Italian keyboard layouts | ✓ | |
| Mouse jiggle keeps the connected computer awake | ✓ | |
| Media-keys home-screen widget: controls the connected computer, or the phone | ✓ | |
| Long-term scan log (opt-in): every device per minute, kept 1, 7 or 30 days, charts per device, JSON export | ✓ | |
| Send any file over Bluetooth; share Blue Pulse's installer over Bluetooth | ✓ | |
| Make the phone discoverable | ✓ | |
| Bluetooth chip info: Bluetooth 5 PHYs, extended advertising, LE Audio / Auracast, estimated version | ✓ | |
| Quick Settings tile to start or stop monitoring | ✓ | |
| Save settings, favorites and trackers to a file, and restore them on another phone | ✓ | |

Some things these apps do aren't possible here. Since Android 13, apps can't turn Bluetooth off, so there is no "turn Bluetooth off when nothing's connected". Ear detection reads AirPods' own Bluetooth broadcasts; that format comes from open-source research, not from Apple, so it may be wrong for some models. Auto-connect on Bluetooth-on only works while Blue Pulse is running, because Android doesn't tell closed apps. The tile and the Connect button work any time.

See [docs/BLUETOOTH_APP_RESEARCH.md](docs/BLUETOOTH_APP_RESEARCH.md) for the 50 apps these features came from.

### Moving to a new phone (Android)

Android 11 and older can't copy Blue Pulse's data to a new phone, so use a backup file; it works on every version.

1. On the old phone, **Settings › Backup › Save backup…**, and pick where to put the file.
2. Move the file to the new phone (USB, SD card, Bluetooth…).
3. On the new phone, **Settings › Backup › Restore…**, pick the file, check what's in it, and tap **Restore**.

The file holds your settings, favorites, own trackers, trusted devices, safe places, terminal macros, volume rules, tracker history and found trackers. Restoring replaces the settings and adds the rest to what's already on the phone. Connection history, battery history, interference history, the scan log, Tile keys and the **Updates from GitHub** switch are left out. The file isn't encrypted and has places in it, so keep it private.

### Broadcasting (Android)

In **Tools › Beacons & virtual peripheral**, turn the phone into a test device: a connectable peripheral, or an iBeacon, AltBeacon, Eddystone-UID or Eddystone-URL beacon.

### Updates (Android, GitHub build)

Off by default. Turn on **Settings › Updates › Updates from GitHub** and Blue Pulse checks this repository's latest release once a day, and whenever you tap **Check now**. When there's a newer version it shows what's new. Then:

1. **Download** fetches `BluePulse-<version>.apk` over HTTPS from GitHub only.
2. Blue Pulse checks that the file is Blue Pulse, that it's newer, and that it's signed with the same key as the installed app. If the release has a `SHA256SUMS.txt` (or a `.sha256` file), it checks that too.
3. **Install** hands the file to Android's installer, which asks you to confirm. The first time, Android also asks you to allow "Install unknown apps" for Blue Pulse. Your settings and history are kept.

With updates off, the app never goes online. The store build (F-Droid and Google Play) doesn't include the updater at all; the store updates it.

## How the direction pointer works

Phones can't measure the angle a Bluetooth signal arrives from, but your body can help. Held against your chest, the phone hears a device a few dB weaker when you face away from it, because your body is in the way. This is the "body fade" trick radio fox hunters use. Tap **Start sweep** and turn slowly in a full circle. Blue Pulse records the signal for every direction you face, smooths it, and points the arrow at the strongest direction. The arrow's color shows confidence (green strong, amber fair, orange weak). Walk a few steps that way and sweep again; the signal gets clearer as you close in.

### Finding a Tile (or any tracker)

Open **Trackers**, then tap **Find (arrow)** on the tracker. Sweep in a circle as described above and walk where the arrow points. Turn on **Beep** to hear a tone that gets higher as you get closer, or **Vibrate** to feel buzzes that get faster, for when you need to be quiet. **Ring** sends the industry-standard "play sound" command for unwanted trackers. Many trackers only accept it when they're away from their owner. Tiles normally ring only for their owner's Tile account, so an unknown Tile may stay silent. In that case, the arrow and the beeps are the way to find it. If it's your own Tile, you can also ring it from the Tile app.

Trackers change their Bluetooth address now and then for privacy. If the tracker goes quiet and the same kind of tracker appears at a similar signal strength, the finder switches to the new address and tells you.

### Finding your own Tile (your wallet, keys…)

1. Hold your Tile against the phone, open **Trackers** and tap **Scan for trackers now**. The tracker with the strongest signal gets a **Closest** badge.
2. Tap **This is mine** on it and give it a name, like "Wallet".
3. From then on it's listed under **My trackers**, with when and where it was last seen. Tap **Find (arrow)** to walk to it.

Your own trackers don't raise "following you" alerts, and the left-behind alert (Settings) tells you if one drops out of range while you're scanning. Tiles keep the same Bluetooth address, so Blue Pulse recognizes yours every time.

A Tile that's connected to the Tile app on this phone may stop advertising, so the scanner can't hear it. For saved devices the finder then reads the signal over a direct Bluetooth connection, sharing the Tile app's connection when there is one, so the arrow keeps working. Ringing your own Tile needs its key. If the Tile app is installed, **Ring in Tile app** opens it so you can ring the Tile there, then come back to the arrow. Or sign in to Tile once in Blue Pulse (below). In the same way, a saved Find Hub tracker gets **Open in Find Hub**, a SmartTag **Open in SmartThings**, and a Tile **Open in Life360**, when those apps are installed.

### Ringing your Tiles from Blue Pulse (GitHub build, optional)

In **Settings › Ring your Tiles**, sign in with your Tile account's email and password, once. Blue Pulse fetches each of your Tiles' keys from Tile, saves them encrypted on the phone (with a key kept in the Android Keystore, and left out of backups and phone-to-phone transfers) and forgets the password. From then on **Ring** under **My trackers**, and **Ring Tile** in the finder, connect to the Tile, prove they're its owner with that key, and play its find tune for 20 seconds. Nothing goes to Tile when you ring; only the sign-in does. **Sign out and delete the keys** removes them.

This uses the same account requests and Bluetooth steps as the Tile app. Tile doesn't publish them, so they come from [node-tile](https://github.com/lesleyxyz/node-tile) by Lesley De Keyser (MIT License, see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)), and may stop working if Tile changes them. Accounts that sign in with a code instead of a password can't use it. The store build (F-Droid, Google Play) has no internet access, so it leaves this out.

For AirTags and other Find My items, the card shows the battery level the tracker broadcasts (full, medium, low or very low). It's rough, but a "low" means it's time for a new CR2032 coin cell.

### Key finders (iTag and other cheap tags)

Generic key finders use standard Bluetooth services, so Blue Pulse can work them without the maker's app. Save one with **This is mine**, then:

- **Ring** makes it beep for 10 seconds.
- **Beep when I walk away** keeps it connected while Blue Pulse is scanning. The tag beeps by itself if the phone goes out of range, and pressing its button rings this phone (even on silent). Press the button again, or tap **Stop** on the notification, to quiet the phone. Blue Pulse tells the tag not to beep before it disconnects on purpose.

### Safe places

In **Settings › Safe places**, add places like home or work (100 to 500 m across). While you're at one, the left-behind alert stays quiet. If you then leave without the item, the alert comes once you're away. Blue Pulse uses the phone's last known location for this.

### Tracker report

In **Trackers**, tap **Report** on any tracker in the history. Blue Pulse makes a PDF on the phone with each time the tracker was heard, where the phone was and how accurate that position is, and the strongest signal. Trackers change their address, so you can put several in one report. You can also add a tracker you read by NFC and your own notes. Look over the preview, then save or share it. The exact positions of your safe places, such as home, are left out unless you turn that off.

The report explains its own limits: positions are approximate, a gap may just mean the app wasn't scanning, and a tracker nearby isn't proof that someone is following you. Trackers recorded before this feature have places but no times for them.

### Found a tracker?

On an NFC phone, open **Trackers › Found a tracker? Tap it with your phone (NFC)** and hold the top of the phone's back against the white side of an AirTag (or the NFC spot of another tag). Blue Pulse saves the link stored in the tag with the time and place. **Open page** shows the maker's page: for an AirTag, Apple's page shows the serial number, and if the owner marked it lost, their message and part of their phone number. Type the serial number into the record to keep it. If a tracker you don't own is following you, that record helps the police find its owner.

### Meshtastic nodes

Meshtastic radios get a **Meshtastic** badge and filter in the scan list. Open yours and tap **Read nodes** to see its battery, how busy the LoRa channel is, and every node it has heard of. The phone has to be paired with the node: the PIN is on its screen, or usually 123456 on nodes without one.

A node talks to one phone at a time, so disconnect it in the Meshtastic app first. Blue Pulse reads the list and disconnects right away. It stops before the messages waiting for your Meshtastic app, because a node hands each of those over only once. It sends nothing over the mesh and changes no settings. Newer firmware sends other nodes' battery and position only after that point, so those are shown only when the node includes them in its list.

### Tablets and screen readers

On a wide screen the tabs move to the side, and from tablet width (840 dp, which includes many phones held sideways) the Scan and Trackers lists stay next to the device you open. Every graph is also described in words for TalkBack.

## How the interference finder works

Phones and PCs can't measure raw radio energy, so Blue Pulse works from what their Bluetooth and Wi-Fi radios do report, and ranks each likely source from 0 to 100:

- **Wi-Fi networks on 2.4 GHz** are the usual culprit. A network scores higher the stronger it is, the wider its channel (a 40 MHz channel covers about half the band Bluetooth hops across) and the busier it says it is (many routers announce how much of the time their channel is in use). Networks on 5 and 6 GHz don't affect Bluetooth and are left out. Blue Pulse also works out which of channels 1, 6 and 11 is quietest for your own router.
- **Your own Wi-Fi connection** gets its own entry when it's on 2.4 GHz, because Wi-Fi and Bluetooth usually share one radio chip and antenna and take turns. If your router's 5 GHz network is in range, Blue Pulse names it.
- **Bluetooth devices** score by signal strength and how often they transmit. One device only uses a sliver of airtime, so on its own it never ranks above medium; a large crowd gets its own entry, since it mainly slows down finding and pairing.
- **Things no scan can see.** Microwave ovens, USB 3 ports and drives, and wireless cameras don't show up in any scan. But while one runs, the radio suddenly hears far fewer packets from devices that are still there. Blue Pulse counts packets every second and flags drops of more than half that last 3 seconds or more, as long as the same devices are heard again afterwards (so they didn't just leave) and the packets that did get through weren't much weaker (so you didn't just walk away). The reception meter then lets you hunt the culprit: switch on a suspect and carry the phone or laptop toward it; reception gets worse the closer you get.
- **Did a fix help?** The before/after test counts Bluetooth packets for a minute, twice. It compares only devices heard both times, each with itself, because the total changes whenever a device arrives or leaves. The result comes with a likely range, worked out from how few packets there were, how much the devices disagree, and how much reception wandered during each measurement. If that range includes no change, it says so instead of guessing. It also says when signals got much stronger or weaker, because then the phone or the devices moved.
- **When is it busiest?** While the monitor runs with the screen on, the app counts the devices in earshot every second and keeps one average per hour, plus how often reception suddenly dropped. An hour is ranked once it's been measured on two days, and each day counts the same however long the app was open. Weekdays are compared hour by hour, so a day doesn't look busy just because it was measured at rush hour. Places aren't told apart.

Every source has a **Find** button (the same direction pointer and warmer/colder finder used for lost devices, which now also tracks Wi-Fi routers) and numbered fixes.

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

Tests (they run on any computer): `cd bluepulse_windows` then `python -m unittest discover tests`. The build script runs them first.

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
    data/        Bluetooth and Wi-Fi scanners, GATT client, SPP serial, paired devices, favorites, key finders, NFC tags, tracker and connection history
    domain/      interference analyzer and sources, direction finder, tracker detector, names
    decoder/     advertising packets, beacons, sensors, Meshtastic, GATT values
    advertiser/  virtual peripheral and beacon broadcaster
    hid/         phone-as-keyboard/mouse (HID device profile)
    service/     foreground scan service, alerts, connection receiver, Quick Settings tile
    audio/       audio finder tone, vibration finder
    export/      CSV export
    widget/      home-screen widget
    ui/          screens and theme
    tile/        the interface for ringing Tiles (each build supplies its own)
  src/github/java/com/stpaulmesh/bluepulse/
    update/      opt-in self-updater
    tile/        Tile sign-in, saved keys and the Tile ringing protocol (ported from node-tile)
  src/store/     the store build's stand-ins: no updater, no Tile sign-in
bluepulse_windows/           Windows app (Python + CustomTkinter + Bleak)
  bluepulse_desktop.py       app
  bluepulse_ble.py           names, beacons and value decoding
  bluepulse_files.py         settings file and CSV safety
  bluepulse_interference.py  interference sources (same rules as the Android app) and netsh parsing
  bluepulse_trackers.py      tracker kinds and AirTag battery (same rules as the Android app)
  tests/                     tests for the interference and tracker rules
  build_windows.bat
  installer/bluepulse.nsi
shared/bluetooth_names.json  company, service and characteristic names used by both apps
```

## Notes

- Android 12+ asks for "Nearby devices". Allowing Location as well lets Android report beacons and trackers it otherwise hides, and lets Blue Pulse remember where favorites and trackers were seen. Android 11 and older need Location turned on to return any Bluetooth scan results.
- Connection history and per-device volume rules work through Android's connect/disconnect broadcasts, so they keep working when Blue Pulse is closed.
- Some device-manager actions (connect audio, unpair, battery, codec) use Android calls that not every phone allows apps to make. Blue Pulse tells you when a phone refuses and points you to Bluetooth settings.
- The GitHub build only goes online if you turn on updates (then only to github.com) or sign in to Tile (then only to Tile's account server, once). The store build (F-Droid / Google Play) has no internet permission at all.
- Android only lists nearby Wi-Fi networks to apps allowed to use Location, and only while Location is on, so the Interference screen asks for it. Windows 11 24H2 and later likewise need Location services turned on (Settings › Privacy & security › Location, including "Let desktop apps access your location") before they list Wi-Fi networks. Blue Pulse doesn't use either to find where you are.
- Android allows apps four Wi-Fi scans every two minutes, so finding a Wi-Fi router other than the one you're connected to updates slowly. Turning off Developer options › Wi-Fi scan throttling makes it live.
- Location is only taken from Android's last known fix; Blue Pulse never turns on GPS by itself, and none of your scan, location or device data leaves the phone unless you export or back it up yourself. That includes Google backups: Blue Pulse keeps its data out of them, so a new phone only gets your favorites and settings when you copy them straight from the old one (Android 12+) or restore a backup file.
- Distance is a rough estimate from signal strength (assumes −59 dBm at 1 m). Walls, bodies and antennas change it a lot.
- Tracker alerts are a helpful hint, not a guarantee: trackers that change their address often can slip past.
