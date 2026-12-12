Blue Pulse 1.1.0 adds a direction finder and a large set of scanning, tracker, GATT and beacon tools.

## Downloads

| Platform | File |
|---|---|
| Android 8.0+ | `BluePulse-1.1.0.apk` (installs over 1.0.0) |
| Windows 10/11 installer | `BluePulse-Setup-1.1.0.exe` |
| Windows portable (no install, runs from USB) | `BluePulse-Portable-1.1.0.exe` |

The Windows files aren't code-signed yet, so SmartScreen may say "Windows protected your PC". Click **More info → Run anyway**.

## What's new

**Finding devices**
- Direction pointer (Android): hold the phone against your chest, tap Start sweep and turn in a circle; the arrow points toward the strongest signal
- Warmer/colder indicator, live signal graph and audio finder on Android and Windows
- Favorites with your own names, last-seen time and location (open in Maps)
- Alerts when a favorite comes back in range, or when any new device appears

**Scanning**
- Classic Bluetooth discovery on Android
- Filters (minimum signal, favorites, trackers, beacons, named, hide trusted) and sorting
- Maker names from Bluetooth company IDs and names for standard services
- Advertising interval estimate
- iBeacon, AltBeacon and Eddystone UID/URL/TLM decoding

**Trackers**
- New Trackers tab with a one-tap scan and saved history
- "Following you" alert also triggers when a tracker shows up at 3 different places

**GATT**
- Notifications/indications, descriptors and larger MTU
- Decoded values for battery, heart rate, temperature, humidity, pressure, device info and more
- Automatic device summary with low-battery warning
- Serial terminal for Nordic UART, HM-10 and Microchip UART devices, with a plotter on Android
- Windows keeps the connection open for read, write, notify and serial
- Pairing and a paired-devices list on Android

**Broadcasting (Android)**
- iBeacon, AltBeacon, Eddystone-UID and Eddystone-URL beacons, plus the connectable test device

## Checksums (SHA-256)

```
e967148286f11573343860d177219d3b14e0abdc440452847fc3b4b447e872d7  BluePulse-1.1.0.apk
a23bfee574667bde1b0a422da50fe16ac7c56cd019ea4a792b786f99934c079b  BluePulse-Setup-1.1.0.exe
6db2faf7d802a8a8354f1c946d7113d88834c82f2c53c02bf9bbc7e985478a4c  BluePulse-Portable-1.1.0.exe
```
