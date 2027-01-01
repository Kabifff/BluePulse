<p align="center">
  <img src="docs/readme/icons/app.png" width="112" height="112" alt="Blue Pulse logo">
</p>
<h1 align="center">Blue Pulse</h1>

<p align="center">
  <a href="https://github.com/Kabifff/BluePulse/releases/latest"><img src="https://img.shields.io/github/v/release/Kabifff/BluePulse?style=flat-square&label=release&color=0F4C9B" alt="Latest release"></a>
  <a href="https://github.com/Kabifff/BluePulse/releases"><img src="https://img.shields.io/github/downloads/Kabifff/BluePulse/total?style=flat-square&label=downloads&color=1A618D" alt="Downloads"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0--or--later-98600F?style=flat-square" alt="License: GPL-3.0-or-later"></a>
  <img src="https://img.shields.io/badge/Android_%C2%B7_Windows-2.4_GHz_%26_BLE-3B5978?style=flat-square" alt="Android and Windows — 2.4 GHz and BLE">
</p>

<p align="center">
  <b>2.4 GHz spectrum &amp; Bluetooth diagnostic tool for Android and Windows.</b><br>
  Map Wi-Fi and Bluetooth interference, point to lost devices, catch unwanted trackers, and inspect GATT services.
</p>

<p align="center">
  <a href="https://github.com/Kabifff/BluePulse/releases/latest/download/BluePulse.apk"><img src="docs/readme/button-android.png" height="54" alt="Download latest release for Android"></a>&nbsp;
  <a href="https://github.com/Kabifff/BluePulse/releases/latest/download/BluePulse-Setup.exe"><img src="docs/readme/button-windows.png" height="54" alt="Download latest release for Windows"></a>&nbsp;
  <a href="https://github.com/Kabifff/BluePulse/releases/latest/download/BluePulse-Portable.exe"><img src="docs/readme/button-portable.png" height="54" alt="Download latest Windows Portable release"></a>
</p>

<p align="center">
  <a href="#at-a-glance">At a glance</a> ·
  <a href="#screenshots">Screenshots</a> ·
  <a href="#download">Download</a> ·
  <a href="#features">Features</a> ·
  <a href="#blue-pulse-for-windows">Windows</a> ·
  <a href="#how-it-works">How it works</a> ·
  <a href="#build">Build</a> ·
  <a href="#privacy">Privacy</a> ·
  <a href="#license">License</a>
</p>

<p align="center">
  <img src="docs/readme/hero.png" width="100%" alt="Blue Pulse for Windows showing live BLE scanning and the 2.4 GHz Wi-Fi overlap chart, with the Android app's Interference and Direction Pointer screens in front">
</p>

Blue Pulse is a free, open-source 2.4 GHz spectrum and Bluetooth diagnostic tool. It listens to Bluetooth traffic around you, rates how crowded the 2.4 GHz band is, pinpoints what's interfering with Bluetooth and gives step-by-step fixes, finds lost devices with a body-fade direction pointer, decodes beacons and raw advertising packets, talks to GATT services and serial devices, and warns you about item trackers that seem to be following you. On Android it also manages paired audio and earbuds, tracks connection history, and turns your phone into a Bluetooth keyboard and media remote.

| What you can do | How Blue Pulse helps |
| --- | --- |
| Diagnose 2.4 GHz interference | Rank nearby Wi-Fi networks, your own 2.4 GHz connection, busy Bluetooth devices, and invisible sources (microwaves, USB 3 hubs) with a live band chart, quietest router channel pick, and step-by-step fixes. |
| Find lost devices | Hold the phone against your chest and sweep in a circle for a direction arrow (Android), or use the warmer/colder meter, live signal graph, and audio/vibration finder (Android &amp; Windows). |
| Spot unwanted trackers | Detect Apple Find My / AirTags, Google Find Hub, Samsung SmartTag, Tile, and generic key finders. Get "following you" alerts, tap found tags via NFC, ring tags, and export a PDF report. |
| Inspect BLE, beacons &amp; serial | Decode raw advertising packets, iBeacon/AltBeacon/Eddystone, wireless weather sensors, Meshtastic node lists, GATT characteristics, and BLE/SPP serial terminals. |
| Manage paired audio &amp; tools | View live audio codecs (SBC, AAC, aptX, LDAC, LC3), AirPods/Beats battery &amp; ear detection, per-device volume rules, auto-connect priority, and a Bluetooth keyboard/touchpad remote on Android. |

## At a glance

<table>
  <tr>
    <td width="33%" valign="top">
      <picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/icons/spectrum-dark.png"><img src="docs/readme/icons/spectrum-light.png" width="44" alt=""></picture><br>
      <b>Live BLE &amp; spectrum scan</b><br>
      <sub>Real-time RSSI, distance estimates, spectrum crowding ratings, packet decoding, beacons, and sensor broadcasts without connecting.</sub>
    </td>
    <td width="33%" valign="top">
      <picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/icons/interference-dark.png"><img src="docs/readme/icons/interference-light.png" width="44" alt=""></picture><br>
      <b>2.4 GHz interference map</b><br>
      <sub>See which Wi-Fi channels sit on top of Bluetooth, find the quietest channel for your router, spot invisible noise drops, and test before/after fixes.</sub>
    </td>
    <td width="33%" valign="top">
      <picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/icons/finder-dark.png"><img src="docs/readme/icons/finder-light.png" width="44" alt=""></picture><br>
      <b>Direction pointer finder</b><br>
      <sub>Body-fade fox-hunting arrow on Android plus warmer/colder distance, audio pitch beeps, vibration, radar, and left-behind alerts with safe places.</sub>
    </td>
  </tr>
  <tr>
    <td valign="top">
      <picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/icons/tracker-dark.png"><img src="docs/readme/icons/tracker-light.png" width="44" alt=""></picture><br>
      <b>Tracker alerts &amp; PDF reports</b><br>
      <sub>Detects AirTag, Find Hub, SmartTag, Tile, and key finders, follows rotating MAC addresses, reads found tags via NFC, and generates police-ready PDF reports.</sub>
    </td>
    <td valign="top">
      <picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/icons/gatt-dark.png"><img src="docs/readme/icons/gatt-light.png" width="44" alt=""></picture><br>
      <b>GATT, serial &amp; Meshtastic</b><br>
      <sub>Browse named services and decoded values, open Nordic UART / HM-10 / SPP terminals with macros and live plotting, and inspect Meshtastic nodes.</sub>
    </td>
    <td valign="top">
      <picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/icons/audio-dark.png"><img src="docs/readme/icons/audio-light.png" width="44" alt=""></picture><br>
      <b>Paired audio &amp; earbuds</b><br>
      <sub>Live Bluetooth codecs, AirPods &amp; Beats battery popups with ear detection, per-device volume rules, battery drain history, and priority auto-connect.</sub>
    </td>
  </tr>
  <tr>
    <td valign="top">
      <picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/icons/tools-dark.png"><img src="docs/readme/icons/tools-light.png" width="44" alt=""></picture><br>
      <b>HID remote &amp; broadcasting</b><br>
      <sub>Turn an Android phone into a Bluetooth keyboard, touchpad, media remote, slide clicker, mouse jiggler, or virtual BLE beacon/peripheral.</sub>
    </td>
    <td valign="top">
      <picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/icons/lock-dark.png"><img src="docs/readme/icons/lock-light.png" width="44" alt=""></picture><br>
      <b>Private &amp; offline by default</b><br>
      <sub>No accounts, ads, telemetry, or cloud sync. Everything stays on your device. The F-Droid/store build has zero internet permission.</sub>
    </td>
    <td valign="top">
      <picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/icons/desktop-dark.png"><img src="docs/readme/icons/desktop-light.png" width="44" alt=""></picture><br>
      <b>Android &amp; Windows</b><br>
      <sub>Shared Bluetooth names, interference scoring, and tracker rules across Android 8+ (phone &amp; tablet) and Windows 10/11 (installed &amp; portable).</sub>
    </td>
  </tr>
</table>

## Screenshots

Real screens from Blue Pulse on Android, drawn with sample nearby devices.

<table>
  <tr>
    <td align="center" valign="top" width="25%"><img src="docs/readme/android-scan.png" width="200" alt="Android: live Bluetooth scan with spectrum status and tracker alert"><br><sub><b>Live scan</b> &amp; spectrum status</sub></td>
    <td align="center" valign="top" width="25%"><img src="docs/readme/android-interference.png" width="200" alt="Android: 2.4 GHz band chart showing Wi-Fi channels overlapping Bluetooth"><br><sub><b>2.4 GHz band</b> overlap map</sub></td>
    <td align="center" valign="top" width="25%"><img src="docs/readme/android-fixes.png" width="200" alt="Android: ranked interference source with numbered step-by-step fixes"><br><sub><b>Ranked fixes</b> for interference</sub></td>
    <td align="center" valign="top" width="25%"><img src="docs/readme/android-finder.png" width="200" alt="Android: direction pointer arrow guiding toward lost car keys"><br><sub><b>Direction pointer</b> finder</sub></td>
  </tr>
  <tr>
    <td align="center" valign="top"><img src="docs/readme/android-trackers.png" width="200" alt="Android: Tracker Detection screen with My trackers and ring/find actions"><br><sub><b>Trackers</b> &amp; safety alerts</sub></td>
    <td align="center" valign="top"><img src="docs/readme/android-device.png" width="200" alt="Android: device details card with advertising interval and live RSSI graph"><br><sub><b>Device details</b> &amp; RSSI graph</sub></td>
    <td align="center" valign="top"><img src="docs/readme/android-beacon.png" width="200" alt="Android: Virtual Peripheral and Beacons broadcaster"><br><sub><b>Beacons</b> &amp; virtual peripheral</sub></td>
    <td align="center" valign="top"><img src="docs/readme/android-light.png" width="200" alt="Android: Blue Pulse in the light theme"><br><sub><b>Light theme</b> · <a href="#blue-pulse-for-windows"><b>Windows →</b></a></sub></td>
  </tr>
</table>

## Download

| For | Download | Notes |
|---|---|---|
| **Android 8.0+** (GitHub build) | [BluePulse.apk](https://github.com/Kabifff/BluePulse/releases/latest/download/BluePulse.apk) | Sideload APK with opt-in in-app updates &amp; optional Tile ringing |
| **Windows 10 / 11** (64-bit installer) | [BluePulse-Setup.exe](https://github.com/Kabifff/BluePulse/releases/latest/download/BluePulse-Setup.exe) | Installs to Program Files, adds Start menu &amp; optional desktop shortcuts |
| **Windows Portable** (USB / no install) | [BluePulse-Portable.exe](https://github.com/Kabifff/BluePulse/releases/latest/download/BluePulse-Portable.exe) | Single EXE; stores settings and logs in `BluePulse_Data\` next to the EXE |
| **Checksums** | [SHA256SUMS.txt](https://github.com/Kabifff/BluePulse/releases/latest/download/SHA256SUMS.txt) | SHA-256 checksum of every file in the newest release |

These links always get the [newest release](https://github.com/Kabifff/BluePulse/releases/latest). Versioned files and older releases are on the [Releases page](https://github.com/Kabifff/BluePulse/releases).

<details>
<summary><b>Installing on Android</b></summary>

1. Download [BluePulse.apk](https://github.com/Kabifff/BluePulse/releases/latest/download/BluePulse.apk) on your phone and open it.
2. If Android asks, allow **Install unknown apps** for your browser or file manager.
3. Updates install directly over previous versions (from `1.6.0` onward) and keep your favorites, trackers, and settings.

</details>

<details>
<summary><b>Installing on Windows</b> · installer and portable edition</summary>

- **Installer (`BluePulse-Setup.exe`):** installs Blue Pulse to Program Files, creates Start menu and optional desktop shortcuts, and registers Blue Pulse in **Settings › Apps**. Upgrades replace the older version in place while keeping your settings.
- **Portable (`BluePulse-Portable.exe`):** no installation or administrator rights required. Settings and logs stay in a `BluePulse_Data\` folder right beside the executable, so you can run it off a USB drive.
- **SmartScreen notice:** The Windows binaries are not code-signed yet, so Windows SmartScreen may show *"Windows protected your PC"*. Click **More info → Run anyway**.

</details>

<details>
<summary><b>Updates</b> · opt-in manual, auto-check, and auto-install (Android &amp; Windows)</summary>

In-app updates are **off / manual by default** — Blue Pulse never connects to the internet unless you ask it to.

Both the **Android GitHub build** (**Settings › Updates**) and **Windows Desktop** (**Updates** button in the sidebar) support three modes:

1. **Manual only** *(default)* — checks GitHub Releases only when you tap/click **Check now**.
2. **Check automatically (notify)** *(opt-in)* — checks in the background and lets you know when a newer release is available.
3. **Check, download &amp; install automatically** *(opt-in)* — downloads the matching release, verifies its SHA-256 checksum against `SHA256SUMS.txt` (and on Android verifies the package ID, version code, and matching signing certificate), and launches the installer.

When an automatic mode is turned on, you can choose **Check on startup** and/or a periodic schedule: **Startup only**, **Every 6 hours**, **Every 12 hours**, **Every 24 hours**, or **Once a week**.

- On **Android**, Android's package installer still asks for your confirmation before replacing the app (and asks for "Install unknown apps" the first time). The **F-Droid / store build** removes the updater and internet permission completely — the store handles updates instead.
- On **Windows**, installed builds download and run the new Setup installer, while portable builds download the new Portable EXE and swap it cleanly on restart.

</details>

<details>
<summary><b>Checking a download</b> · SHA-256 verification</summary>

Compare your downloaded file's SHA-256 hash against [SHA256SUMS.txt](https://github.com/Kabifff/BluePulse/releases/latest/download/SHA256SUMS.txt):

- **PowerShell:** `Get-FileHash .\BluePulse-Setup.exe`
- **Windows Command Prompt:** `certutil -hashfile BluePulse-Setup.exe SHA256`
- **Linux / macOS:** `sha256sum BluePulse.apk`

Blue Pulse's built-in updater checks these SHA-256 hashes automatically before installing anything.

</details>

### Uninstalling

- **Android:** Press and hold the Blue Pulse icon and tap **Uninstall**, or open **Settings › Apps › Blue Pulse › Uninstall**.
- **Windows (Installer):** Open **Settings › Apps › Installed apps** (Windows 11) or **Apps &amp; features** (Windows 10), select **Blue Pulse**, and click **Uninstall**.
- **Windows (Portable):** Delete `BluePulse-Portable-<version>.exe` and its adjacent `BluePulse_Data\` folder.

## Features

Tap any group below to expand the full Android and Windows comparison. See [docs/BLUETOOTH_APP_RESEARCH.md](docs/BLUETOOTH_APP_RESEARCH.md) for the 50 apps these capabilities were modeled after.

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/icons/finder-dark.png"><img src="docs/readme/icons/finder-light.png" width="28" align="center" alt=""></picture>&nbsp; <b>Finding devices</b> · direction pointer, radar, audio &amp; vibration finder, favorites, safe places</summary>

| Feature | Android | Windows |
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

</details>

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/icons/spectrum-dark.png"><img src="docs/readme/icons/spectrum-light.png" width="28" align="center" alt=""></picture>&nbsp; <b>Scanning &amp; decoding</b> · BLE &amp; Classic, beacons, wireless sensors, raw packets, CSV export</summary>

| Feature | Android | Windows |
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

</details>

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/icons/interference-dark.png"><img src="docs/readme/icons/interference-light.png" width="28" align="center" alt=""></picture>&nbsp; <b>2.4 GHz interference</b> · band map, quietest channel, invisible noise meter, before/after test</summary>

On Android this is the **Noise** tab; on Windows, the **Interference** tab next to Finder.

| Feature | Android | Windows |
|---|:-:|:-:|
| Ranked list of what's disturbing Bluetooth: nearby Wi-Fi networks, your own Wi-Fi connection, busy Bluetooth devices and crowds | ✓ | ✓ |
| Map of the 2.4 GHz band showing which Wi-Fi networks sit on top of Bluetooth, and the quietest channel for your router | ✓ | ✓ |
| Step-by-step fixes for each source, with buttons for Wi-Fi settings, your router's settings page, and "Mark as mine" | ✓ | ✓ |
| Find any source: direction pointer for Bluetooth devices and Wi-Fi routers | ✓ | Warmer / colder |
| Spots reception drops caused by things no scan can see (microwave ovens, USB 3 gear, wireless cameras) | ✓ | ✓ |
| Reception meter for hunting those down | ✓ | ✓ (separate window) |
| Before/after test: measure, change one thing, measure again, and see whether it helped | ✓ | |
| History: the busiest hours of the day and days of the week, from eight weeks of counts kept on the phone | ✓ | |

</details>

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/icons/tracker-dark.png"><img src="docs/readme/icons/tracker-light.png" width="28" align="center" alt=""></picture>&nbsp; <b>Trackers &amp; safety</b> · AirTag, Find Hub, SmartTag, Tile, key finders, NFC tap, PDF reports</summary>

| Feature | Android | Windows |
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

</details>

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/icons/gatt-dark.png"><img src="docs/readme/icons/gatt-light.png" width="28" align="center" alt=""></picture>&nbsp; <b>Connecting (GATT, serial &amp; Meshtastic)</b> · services, live logs, UART/SPP terminal, plotter</summary>

| Feature | Android | Windows |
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

</details>

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/icons/audio-dark.png"><img src="docs/readme/icons/audio-light.png" width="28" align="center" alt=""></picture>&nbsp; <b>Paired devices &amp; audio (Android)</b> · codecs, AirPods/Beats popups, ear detection, auto-connect</summary>

| Feature | Android | Windows |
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

*Platform limits:* Since Android 13, apps can't turn Bluetooth off, so there is no "turn Bluetooth off when nothing's connected". Ear detection reads AirPods' Bluetooth broadcasts based on open-source research rather than Apple documentation, so behavior can vary by model. Auto-connect on Bluetooth-on only runs while Blue Pulse is open because Android doesn't wake closed apps for that event; the Quick Settings tile and Connect button work anytime.

</details>

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/icons/tools-dark.png"><img src="docs/readme/icons/tools-light.png" width="28" align="center" alt=""></picture>&nbsp; <b>Tools, broadcasting &amp; backup (Android)</b> · HID remote, beacons, scan log, tablets &amp; TalkBack</summary>

| Feature | Android | Windows |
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

- **Broadcasting:** In **Tools › Beacons &amp; virtual peripheral**, turn the phone into a connectable test peripheral or broadcast an iBeacon, AltBeacon, Eddystone-UID, or Eddystone-URL beacon.
- **Moving to a new phone:** Use **Settings › Backup › Save backup…** and **Restore…** on any Android version. The backup includes settings, favorites, own trackers, trusted devices, safe places, terminal macros, volume rules, tracker history, and found trackers (excluding connection/battery/interference histories, the scan log, Tile keys, and update preferences). The file isn't encrypted and contains locations, so keep it private.
- **Tablets and screen readers:** On wide screens (840 dp+, including landscape phones), tabs move to the side and the Scan and Trackers lists stay visible beside the selected device. Every chart is also described in words for TalkBack.

</details>

## Blue Pulse for Windows

Blue Pulse Desktop brings the same Bluetooth database, interference rules, tracker detection, and GATT tools to Windows 10 and 11 — available as a standard installer or a single-file portable executable that runs from a USB stick.

<p align="center">
  <img src="docs/readme/windows-desktop.png" width="90%" alt="Blue Pulse Desktop for Windows showing live BLE device scanning, filters, and the 2.4 GHz Wi-Fi vs Bluetooth interference chart">
</p>

- **Live BLE spectrum scanner** with RSSI, distance estimates, company IDs, standard service names, beacon decoding, custom filters, trusted devices, favorites, alerts on new devices, and CSV export.
- **2.4 GHz Interference tab &amp; Reception Meter** using Windows Wi-Fi scans (`netsh`) paired with live BLE packet-drop detection to spot crowded Wi-Fi channels, 40 MHz overlap, microwave ovens, and noisy USB 3 ports.
- **Finder &amp; GATT Inspector** with warmer/colder proximity, audio pitch finder, live signal graph, decoded GATT characteristics, notifications, and BLE UART serial terminal.
- **Dark, Light, and Pure Black (OLED)** themes plus **opt-in automatic updates** (manual, auto-check, or auto-install on startup and every 6 / 12 / 24 hours or weekly) with SHA-256 verification.

## How it works

<details>
<summary><b>How the direction pointer &amp; tracker tools work</b></summary>

- **Body-fade direction pointer:** Phones can't measure the angle a Bluetooth signal arrives from directly, but your body absorbs 2.4 GHz radio energy. Held against your chest, the phone hears a device a few dB weaker when you face away from it — the classic "body fade" technique used in radio fox hunting. Tap **Start sweep** and turn slowly in a full circle: Blue Pulse records RSSI across every heading, smooths it, and points the arrow at the strongest direction (green strong, amber fair, orange weak). Walk a few steps and sweep again as you close in.
- **Finding a tracker (including rotating addresses):** Open **Trackers** and tap **Find (arrow)**. Turn on **Beep** or **Vibrate** for eyes-free hunting, or tap **Ring** to send the industry-standard unwanted-tracker sound command. If a tracker rotates its Bluetooth MAC address mid-search and the same tracker kind reappears at a similar signal level, the finder follows it automatically and notifies you.
- **Saving &amp; ringing your own Tiles:** Hold your Tile against the phone, tap **Scan for trackers now** (strongest gets a **Closest** badge), then tap **This is mine** to move it under **My trackers**. Saved Tiles don't trigger "following you" alerts and support left-behind alerts (paused inside your **Safe places**, 100–500 m radius). Even when connected to the Tile app, Blue Pulse reads signal strength over a direct connection so the arrow keeps working. On the **GitHub build**, **Settings › Ring your Tiles** lets you sign in once to fetch your Tiles' keys (stored encrypted in Android Keystore, excluded from backups, password forgotten immediately) to ring your Tiles locally for 20 seconds — ported from [node-tile](https://github.com/lesleyxyz/node-tile) (MIT).
- **Generic key finders (iTag style):** Save with **This is mine** to ring for 10 seconds, enable **Beep when I walk away**, or press the tag's button to ring your phone even on silent.
- **Tracker PDF reports &amp; NFC tap:** Tap **Report** on any tracker in history to generate an on-device PDF (including timestamps, approximate places, accuracy, strongest signal, multiple rotating addresses, NFC tag records, and notes — with your Safe places redacted by default). Found a physical tag? Open **Trackers › Found a tracker? Tap it with your phone (NFC)** to save its tag link, time, and place, and open the maker's lookup page for its serial number.
- **Meshtastic nodes:** Meshtastic radios get a **Meshtastic** badge and filter. Pair the node, disconnect it from the Meshtastic app, and tap **Read nodes** to view its battery, LoRa channel utilization, and heard nodes (signal, hops, last heard). Blue Pulse reads the node list and disconnects before pending chat messages so nothing is consumed or modified.

</details>

<details>
<summary><b>How the 2.4 GHz interference finder works</b></summary>

Phones and PCs don't expose raw RF spectrum analyzers, so Blue Pulse analyzes what their Bluetooth and Wi-Fi radios do report and scores each likely source from `0` to `100`:

- **Wi-Fi networks on 2.4 GHz:** Scored by signal strength, channel width (a 40 MHz channel spans roughly half of Bluetooth's band), and BSS channel utilization where routers advertise it. 5 GHz and 6 GHz networks don't interfere with Bluetooth and are ignored. Blue Pulse also recommends the quietest router channel among `1`, `6`, and `11`.
- **Your own 2.4 GHz Wi-Fi connection:** Scored separately because Wi-Fi and Bluetooth typically share one radio chip and antenna. If your router's 5 GHz SSID is visible, Blue Pulse names it so you can switch right away.
- **Bluetooth devices &amp; crowds:** Individual devices score by RSSI and advertising rate (capped at medium alone); dense crowds get their own entry because they slow discovery and pairing.
- **Invisible interferers (microwaves, USB 3, wireless cameras):** Blue Pulse counts BLE packets every second and flags sudden drops exceeding 50% lasting 3+ seconds — only when the same devices return afterward and surviving packets didn't weaken (ruling out walking away). Use the **Reception meter** to walk toward suspects and watch reception dip.
- **Before / after fix test (Android):** Measures packets for one minute before and after a change, comparing only devices present in both runs and reporting a confidence range (never guessing when the range includes no change, and warning if signal strengths shifted because something moved).
- **Busiest-hours history (Android):** Keeps eight weeks of hourly device counts and reception-drop rates while monitoring with the screen on, weighting each day equally and comparing weekdays hour by hour.

</details>

## Editions

| Edition | Platform | Updates &amp; Network | Where |
|---|---|---|---|
| **GitHub build** | Android 8.0+ | Opt-in GitHub Releases updater + optional one-time Tile sign-in | [GitHub Releases](https://github.com/Kabifff/BluePulse/releases/latest) |
| **Store build** | Android 8.0+ | Zero internet permission; updated by the store | F-Droid (see `store/fdroid/`) &amp; Google Play |
| **Windows Installer** | Windows 10/11 (64-bit) | Opt-in GitHub Releases updater | [GitHub Releases](https://github.com/Kabifff/BluePulse/releases/latest) |
| **Windows Portable** | Windows 10/11 (64-bit) | Opt-in GitHub Releases updater; USB-friendly `BluePulse_Data\` | [GitHub Releases](https://github.com/Kabifff/BluePulse/releases/latest) |

## Build

### Android

Requirements: JDK 17+, Android SDK 35 (Android Studio installs both).

```bash
./gradlew test assembleGithubRelease      # sideload APK with the opt-in updater
./gradlew assembleStoreRelease            # F-Droid / store APK (no updater, no internet permission)
./gradlew bundleStoreRelease              # App Bundle for Google Play (same store build)
```

Outputs land in `app/build/outputs/apk/github/release/`, `app/build/outputs/apk/store/release/`, and `app/build/outputs/bundle/storeRelease/`. For local testing use `./gradlew assembleGithubDebug` or `assembleStoreDebug`.

<details>
<summary><b>Release signing, GitHub Actions &amp; F-Droid</b></summary>

To sign Android releases locally, create `keystore.properties` in the project root (never commit it):

```properties
storeFile=/path/to/bluepulse-release.jks
storePassword=…
keyAlias=bluepulse
keyPassword=…
```

Without it, release builds come out unsigned (which F-Droid requires for the `store` flavor). Keep the same release key across versions: both Android and Blue Pulse's in-app updater reject APKs signed with a different key.

- **`.github/workflows/android.yml`** runs unit tests on every push, builds `BluePulse-<version>.apk`, and verifies the `store` build contains no Play Services or updater code. Release signing uses secrets `BLUEPULSE_KEYSTORE_BASE64`, `BLUEPULSE_KEYSTORE_PASSWORD`, `BLUEPULSE_KEY_ALIAS`, and `BLUEPULSE_KEY_PASSWORD`.
- **`.github/workflows/windows.yml`** runs the Windows test suite and builds both the NSIS installer and portable EXE on a Windows runner.
- **`.github/workflows/release.yml`** tags `v<version>` and publishes Android, Windows, and `SHA256SUMS.txt` whenever `versionName` changes in `app/build.gradle.kts` (bump `versionCode` and Windows versions together).
- **F-Droid:** Blue Pulse is GPL-3.0, uses only free libraries from Google/Maven Central, and has no Play Services or tracking. Metadata lives in `fastlane/metadata/android/en-US/`, the recipe is [`store/fdroid/com.stpaulmesh.bluepulse.yml`](store/fdroid/com.stpaulmesh.bluepulse.yml), and release steps are in [`store/RELEASING.md`](store/RELEASING.md).

</details>

### Windows

Requirements: Python 3.12 (64-bit) and, for the installer, [NSIS 3](https://nsis.sourceforge.io).

```bash
cd bluepulse_windows
python -m unittest discover tests   # runs on any OS
pip install -r requirements.txt
python bluepulse_desktop.py         # run from source
```

On Windows, run `build_windows.bat` inside `bluepulse_windows\` to run tests and build `dist\BluePulse\`, `dist\BluePulse-Portable.exe`, and the NSIS setup installer.

## Project layout

| Path | What's in it |
|---|---|
| `app/src/main/java/com/stpaulmesh/bluepulse/` | Core Android app (Kotlin + Jetpack Compose): `data/` scanners &amp; GATT/SPP/history, `domain/` interference/finder/tracker rules, `decoder/` packets/beacons/sensors/Meshtastic, `advertiser/`, `hid/` Bluetooth remote, `service/`, `audio/`, `export/`, `widget/`, `ui/`, `tile/` |
| `app/src/github/` | GitHub flavor extras: opt-in self-updater (`update/`) and optional Tile sign-in &amp; ringing (`tile/`) |
| `app/src/store/` | F-Droid &amp; Play Store flavor stand-ins (no updater, no Tile sign-in, no internet permission) |
| `bluepulse_windows/` | Windows Desktop app (Python + CustomTkinter + Bleak): `bluepulse_desktop.py`, `bluepulse_ble.py`, `bluepulse_interference.py`, `bluepulse_trackers.py`, `bluepulse_updater.py`, `bluepulse_files.py`, `tests/`, and `installer/bluepulse.nsi` |
| `shared/bluetooth_names.json` | Bluetooth company, service, and characteristic names shared by Android and Windows |
| `fastlane/` &amp; `store/` | F-Droid build recipe, store descriptions, release notes, and store screenshots |
| `docs/readme/` | Graphics and framed screenshots shown on this page |

## Privacy

Blue Pulse has **no accounts, ads, analytics, or tracking**.

- **Offline by default:** The GitHub build only goes online if you enable updates (only to `github.com`) or sign in to Tile (only to Tile's account server, once). The store build (F-Droid / Google Play) requests **no internet permission at all**.
- **Location stays on device:** Android 12+ requests "Nearby devices"; allowing Location additionally lets Android surface beacons, trackers, and nearby Wi-Fi networks, and lets Blue Pulse remember where favorites/trackers were last seen. Android 11 and older require Location for any BLE scan results. Windows 11 24H2+ likewise requires Location services enabled (*Settings › Privacy &amp; security › Location › Let desktop apps access your location*) before Windows lists Wi-Fi networks. Blue Pulse only reads Android's last known fix, never activates GPS on its own, opts out of Google cloud backups, and never transmits scan or location data.
- **Background broadcasts &amp; limits:** Connection history and per-device volume rules use Android's connect/disconnect broadcasts so they keep working when closed. Some device-manager actions (connect audio, unpair, battery, codec) depend on phone vendor permissions; Blue Pulse explains when a phone restricts them. Android throttles Wi-Fi scans to 4 per 2 minutes unless *Developer options › Wi-Fi scan throttling* is disabled. Distance estimates (assuming −59 dBm at 1 m) vary with walls, bodies, and antennas; tracker alerts are a helpful warning rather than a guarantee.

## License

Blue Pulse is free software under the **GNU General Public License v3.0 or later** (see [LICENSE](LICENSE)).  
Copyright © 2026 Christopher Ferguson. It comes with ABSOLUTELY NO WARRANTY.

Third-party attributions — including the optional Tile ringing protocol ported from [node-tile](https://github.com/lesleyxyz/node-tile) by Lesley De Keyser (MIT License) — are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

<br>

<p align="center">
  <img src="docs/readme/icons/app.png" width="72" alt="Blue Pulse icon: deep blue pulse waveform inside concentric signal rings">
  <br>
  <sub>Made in Saint Paul, Minnesota · <a href="https://stpaulmesh.com">stpaulmesh.com</a></sub>
</p>
