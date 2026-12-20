# Bluetooth utility apps for Android: feature research

December 2026. This research decided what went into Blue Pulse 1.2.0.

## How the list was built

No one publishes a ranked "top 50" of Bluetooth utilities, so this is a curated list of 50 widely used Android Bluetooth apps in seven groups: scanners and developer tools, serial and maker tools, tracker detectors and finders, audio and device managers, keyboard/mouse (HID) apps, and file sharing. Sources were Google Play and F-Droid listings, developer pages and GitHub READMEs (nRF Connect, AirGuard, Bluetooth Volume Manager), plus review articles (How-To Geek, Gizmodo, BleepingComputer, fone.tips). Store descriptions are written by the developers, so read the feature lists as claims, not as tested facts.

**Status** in the table means:
- **Had**: Blue Pulse already did this before 1.2.0.
- **Added**: new in 1.2.0.
- **Not added**: reason given below the table.

## The 50 apps

| # | App | Group | Main features | Blue Pulse status |
|---|---|---|---|---|
| 1 | nRF Connect for Mobile (Nordic) | Scanner / dev | Scan, RSSI graph, packet history, GATT client and server, advertiser, macros, DFU, CSV export | Had (scan, graph, GATT, advertiser, CSV). **Added**: macros in the terminal. Not added: DFU |
| 2 | LightBlue (Punch Through) | Scanner / dev | Scan, read/write/notify, virtual peripherals | Had |
| 3 | BLE Scanner (Connect & Notify) | Scanner / dev | Scan, RSSI, GATT, beacons | Had |
| 4 | BLE Finder: Bluetooth Scanner | Scanner / finder | Signal gauge, search, saved names | Had |
| 5 | BleSmith: BLE GATT Debugger | Dev | GATT debugging and logging | Had |
| 6 | nRF Toolbox | Dev | Heart rate, glucose, UART, and other standard-profile demos | Had (decoded standard values, UART) |
| 7 | nRF Device Firmware Update | Dev | Nordic DFU / McuManager firmware updates | Not added |
| 8 | Bluefruit Connect (Adafruit) | Maker | UART, plotter, controller pad, color picker | Had (UART, plotter). **Added**: macro buttons, hex, timestamps |
| 9 | Simplicity Connect (Silicon Labs) | Dev | Scan, GATT, throughput and range tests | Had (scan, GATT) |
| 10 | ST BLE Sensor | Dev | Sensor dashboards for ST boards | Had (generic decoded values) |
| 11 | Microchip Bluetooth Data | Dev | Transparent UART, OTA | Had (Microchip UART) |
| 12 | Radar: Track BLE Beacons | Beacon | Beacon tracking, proximity | Had |
| 13 | Beacon Scanner | Beacon | iBeacon / Eddystone / AltBeacon decoding, logging | Had |
| 14 | Beacon Simulator | Beacon | Broadcast iBeacon / Eddystone / AltBeacon | Had |
| 15 | Locate Beacon (Radius Networks) | Beacon | Beacon distance, calibration | Had |
| 16 | Serial Bluetooth Terminal (Kai Morich) | Serial | Classic SPP and BLE serial, macros with repeat, hex mode, timestamps, log save | **Added**: classic SPP terminal, macros with auto-repeat, hex send/view, timestamps, local echo, log sharing |
| 17 | Bluetooth Terminal HC-05 | Serial | Classic SPP terminal for HC-05/06 | **Added** (classic SPP terminal) |
| 18 | BlueTerm | Serial | Classic SPP terminal | **Added** |
| 19 | Arduino Bluetooth Controller | Maker | Terminal, button pad, switch mode | **Added** (macro buttons cover the button pad) |
| 20 | Bluetooth Electronics (keuwlsoft) | Maker | Drag-and-drop control panels, graphs | Partly (plotter, macros). Not added: custom panels |
| 21 | Dabble (STEMpedia) | Maker | Gamepad, sensor streaming to boards | Partly (macros) |
| 22 | RemoteXY | Maker | Custom GUI builder for microcontrollers | Not added |
| 23 | AirGuard (TU Darmstadt) | Trackers | Detects AirTag, SmartTag, Tile; alerts after 3 places; plays a sound on the tracker | Had (detection, follow alert, history). **Added**: play sound on tracker |
| 24 | Tracker Detect (Apple) | Trackers | Manual scan for Find My trackers, play sound | Had (manual scan). **Added**: play sound |
| 25 | SmartThings Find (Samsung) | Trackers | Find Galaxy devices and SmartTags through Samsung's network | Not added (needs Samsung account and network) |
| 26 | Tile | Trackers | Ring a Tile, crowd-sourced location | **Added**: find a Tile with the direction arrow and audio finder, and try the industry "play sound" command. Not added: owner ringing and crowd-sourced location (need Tile's account and servers) |
| 27 | Google Find Hub (Find My Device) | Trackers | Crowd-sourced finding, unknown-tracker alerts | Not added (needs Google's network) |
| 28 | Wunderfind | Finder | Warmer/colder distance score, radar | Had (finder, radar, direction pointer, audio) |
| 29 | Bluetooth Tools: Pair & Find | Finder / manager | Pair, scan, find | Had |
| 30 | Bluetooth Pair: Finder Scanner | Finder / manager | Scan, pair, connect | Had (scan, pair). **Added**: connect/disconnect audio |
| 31 | Chipolo | Trackers | Ring tag, separation alert, last-seen location | Had (last seen + map). **Added**: left-behind (separation) alert |
| 32 | Bluetooth Auto Connect (Magdalm) | Manager | Auto-connect on events, connect profiles, widget | **Added**: connect/disconnect audio. Not added: event-triggered auto-connect |
| 33 | BToolkit | Manager | Auto-connect, per-device volume, launch app on connect | **Added**: per-device volume on connect, auto-play |
| 34 | Bluetooth Audio Connect Widget | Manager | One-tap connect, battery, codec info, restore volume, auto-resume | **Added**: battery, codec, connect/disconnect, saved volume, auto-play |
| 35 | Bluetooth Battery Indicator | Battery | Battery levels of connected devices, widget | **Added** (battery in device manager) |
| 36 | BatON | Battery | Battery monitor and history for Bluetooth devices | **Added** (live battery). Not added: battery history graph |
| 37 | AirBattery | Battery | AirPods battery from advertising packets | Not added |
| 38 | MaterialPods | Battery | AirPods pop-up with battery | Not added |
| 39 | Bluetooth Volume Manager (BlueMusic) | Audio | Per-device volumes, lock volume, autoplay, launch apps | **Added**: per-device media volume, autoplay |
| 40 | A2DP Volume | Audio | Set volume on connect, restore on disconnect, location of last disconnect | **Added**: volume on connect, place of last disconnect |
| 41 | Bluetooth Volume Control | Audio | Per-device media and call volume | **Added** (media volume) |
| 42 | Sound Trigger: Auto Volume | Audio | Volume rules on connect | **Added** |
| 43 | Bluetooth Audio Widget Battery | Battery | Widget with battery levels | Partly (battery in app; existing widget shows scan status) |
| 44 | Galaxy Wearable (Samsung) | Manager | Earbuds settings, battery, find earbuds | Partly (battery, finder, connection history) |
| 45 | Bluke | HID | Keyboard, trackpad, game controller, media remote | **Added**: keyboard, touchpad, media remote |
| 46 | Bluetooth Keyboard & Mouse (AppGround) | HID | Serverless keyboard/mouse for PC, Mac, TV | **Added** |
| 47 | Bluetooth Keyboard Mouse (bench.hid) | HID | Keyboard, touchpad, media remote | **Added** |
| 48 | Tilt Mouse | HID | Touchpad, tilt-to-move | **Added** touchpad. Not added: tilt |
| 49 | Bluetooth File Transfer | Files | Send and receive files over Bluetooth | **Added**: send any file over Bluetooth |
| 50 | Bluetooth App Sender | Files | Send installed apps' APKs over Bluetooth | **Added**: share Blue Pulse's installer |

Small "info" apps (Bluetooth version checkers, BLE capability checkers) are spread across many near-identical listings. Their shared features were added as **Bluetooth chip info**: Bluetooth 5 PHYs, extended and periodic advertising, LE Audio and Auracast support, hardware filtering, and an estimated Bluetooth version.

## What 1.2.0 adds (Android)

| Feature | Inspired by |
|---|---|
| **Tools tab** collecting everything below | — |
| **Paired devices & audio**: live link state, connected profiles, battery %, A2DP codec (e.g. "LDAC • 96 kHz • 24-bit"), connect / disconnect audio, unpair | Bluetooth Audio Connect Widget, Bluetooth Auto Connect, BToolkit, Battery Indicator, BatON |
| **Per-device audio rules**: set the media volume and optionally press play when a device connects, even with Blue Pulse closed | Bluetooth Volume Manager, A2DP Volume, Bluetooth Volume Control |
| **Connection history**: every connect and disconnect, with time, total connected time, and the place the link last dropped (open in Maps) | A2DP Volume, Galaxy Wearable, "find my earbuds" apps |
| **Left-behind alert**: warns when a favorite drops out of range for 2 minutes while scanning, and links to where it was last heard | Chipolo, Tile separation alerts |
| **Play sound on tracker**: the cross-industry unwanted-tracker sound command, with the AirTag sound characteristic as a fallback | AirGuard, Tracker Detect |
| **Bluetooth keyboard, touchpad, media remote and slide clicker** (HID device profile, Android 9+) | Bluke, Bluetooth Keyboard & Mouse, Tilt Mouse |
| **Classic serial terminal (SPP)** for HC-05/06, ESP32, OBD-II and GPS modules | Serial Bluetooth Terminal, BlueTerm, Bluetooth Terminal HC-05 |
| **Better terminal** (BLE UART and SPP): 6 saved macro buttons, auto-repeat, hex send, hex view, timestamps, local echo, CR/LF/CR+LF, share log | Serial Bluetooth Terminal, nRF Connect macros, Arduino Bluetooth Controller |
| **Send a file over Bluetooth**, and **share Blue Pulse** itself over Bluetooth | Bluetooth File Transfer, Bluetooth App Sender |
| **Make phone discoverable** for 2 minutes | Bluetooth managers |
| **Bluetooth chip info** | Bluetooth version / BLE checker apps |
| **Quick Settings tile** to start or stop monitoring | Common in scanner and finder apps |

## Not added, and why

- **Firmware updates (DFU, McuManager)**: vendor-specific protocols and large libraries; one mistake can brick a device.
- **Crowd-sourced finding (Tile, SmartThings Find, Find Hub)**: needs the vendor's account and network.
- **AirPods battery pop-ups (AirBattery, MaterialPods)**: decoding Apple's proximity-pairing messages is possible, but the format is undocumented and changes. A good candidate for a later release.
- **Custom control panels (Bluetooth Electronics, RemoteXY)**: a project of its own. Macro buttons cover the common "button pad" use.
- **Event-triggered auto-connect** (connect when the screen turns on or the phone starts charging): newer Android versions restrict apps from connecting audio on their own. The connect button is best effort for the same reason.
- **Codec switching**: Android exposes this only to system apps. Blue Pulse shows the codec but doesn't change it.
- **Tilt-to-move mouse, call volume per device, battery history graph**: lower value; could come later.
- **Windows app**: these features are Android-only for now. Most of them (HID device, A2DP control, system connection events) have no direct equivalent in the Windows Bluetooth APIs that the desktop app uses.

## Tile ringing

Tile's own ring command is authenticated with a per-tag key that lives in the owner's Tile account ([node-tile](https://www.npmjs.com/package/node-tile), [Kumar et al., USENIX Security 2026](https://arxiv.org/abs/2510.00350v1)). A phone that isn't the owner's can't produce it, and getting it would mean asking for the user's Tile login. Blue Pulse doesn't do that. It sends the non-owner "play sound" command from the Apple/Google unwanted-tracker specification (DULT) instead. Trackers that implement the spec accept it, and the app says so when a Tile doesn't. Either way, the direction arrow, warmer/colder indicator and audio finder lead you to the Tile.

## Platform caveats (shown in the app too)

- Battery % appears only for devices that report it to Android (most headsets do).
- Connect/disconnect audio, unpair, battery and codec go through Android calls that ordinary apps can't always reach. Where a phone refuses, Blue Pulse says so and points to Bluetooth settings.
- The HID device profile is missing on a few phones; the Remote screen says so.
- Trackers usually beep only when separated from their owner.
