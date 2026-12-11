"""
Blue Pulse Desktop - Bluetooth decoding helpers (names, beacons, standard GATT values)
Copyright (C) 2026 Christopher Ferguson

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.
"""
import json
import os
import struct
import sys
from typing import Dict, List, Optional, Tuple

BASE_UUID_SUFFIX = "-0000-1000-8000-00805f9b34fb"

UART_PROFILES = [
    # name, service, rx (write), tx (notify)
    ("Nordic UART", "6e400001-b5a3-f393-e0a9-e50e24dcca9e",
     "6e400002-b5a3-f393-e0a9-e50e24dcca9e", "6e400003-b5a3-f393-e0a9-e50e24dcca9e"),
    ("Microchip Transparent UART", "49535343-fe7d-4ae5-8fa9-9fafd205e455",
     "49535343-8841-43f4-a8d4-ecbe34729bb3", "49535343-1e4d-4bd9-ba61-23c647249616"),
    ("HM-10 / CC254x serial", "0000ffe0" + BASE_UUID_SUFFIX,
     "0000ffe1" + BASE_UUID_SUFFIX, "0000ffe1" + BASE_UUID_SUFFIX),
]

APPEARANCE = {
    0: "Unknown", 1: "Phone", 2: "Computer", 3: "Watch", 4: "Clock", 5: "Display",
    6: "Remote control", 7: "Eyeglasses", 8: "Tag", 9: "Keyring", 10: "Media player",
    11: "Barcode scanner", 12: "Thermometer", 13: "Heart rate sensor", 14: "Blood pressure monitor",
    15: "HID (keyboard / mouse / gamepad)", 16: "Glucose meter", 17: "Running/walking sensor",
    18: "Cycling sensor", 49: "Pulse oximeter", 50: "Weight scale", 81: "Outdoor sports device",
}
BODY_LOCATIONS = ["Other", "Chest", "Wrist", "Finger", "Hand", "Ear lobe", "Foot"]
STRING_CHARS = {"2A00", "2A24", "2A25", "2A26", "2A27", "2A28", "2A29"}
URL_SCHEMES = ["http://www.", "https://www.", "http://", "https://"]
URL_EXPANSIONS = [".com/", ".org/", ".edu/", ".net/", ".info/", ".biz/", ".gov/",
                  ".com", ".org", ".edu", ".net", ".info", ".biz", ".gov"]


def _names_file() -> Optional[str]:
    here = os.path.dirname(os.path.abspath(__file__))
    candidates = [
        os.path.join(getattr(sys, "_MEIPASS", here), "bluetooth_names.json"),
        os.path.join(here, "bluetooth_names.json"),
        os.path.join(here, "..", "shared", "bluetooth_names.json"),
        os.path.join(here, "..", "..", "shared", "bluetooth_names.json"),
    ]
    return next((c for c in candidates if os.path.exists(c)), None)


def _load_names() -> Dict[str, Dict[str, str]]:
    path = _names_file()
    if not path:
        return {"companies": {}, "services": {}, "characteristics": {}, "descriptors": {}}
    with open(path, "r", encoding="utf-8") as f:
        data = json.load(f)
    return {k: {kk.upper(): vv for kk, vv in v.items()} for k, v in data.items() if isinstance(v, dict)}


NAMES = _load_names()


def short_id(uuid: str) -> str:
    """'2A19' for standard 16-bit UUIDs, otherwise the full uppercase UUID."""
    u = str(uuid).upper()
    if len(u) == 36 and u.startswith("0000") and u.endswith(BASE_UUID_SUFFIX.upper()):
        return u[4:8]
    return u


def company_name(company_id: Optional[int]) -> Optional[str]:
    if company_id is None:
        return None
    return NAMES.get("companies", {}).get(f"{company_id:04X}")


def service_name(uuid: str) -> Optional[str]:
    return NAMES.get("services", {}).get(short_id(uuid))


def characteristic_name(uuid: str) -> Optional[str]:
    return NAMES.get("characteristics", {}).get(short_id(uuid))


def descriptor_name(uuid: str) -> Optional[str]:
    return NAMES.get("descriptors", {}).get(short_id(uuid))


def label(name: Optional[str], uuid: str) -> str:
    return f"{name} ({short_id(uuid)})" if name else str(uuid).upper()


# --------------------------------------------------------------------------- GATT values
def _u16(v: bytes, i: int) -> int:
    return v[i] | (v[i + 1] << 8)


def _s16(v: bytes, i: int) -> int:
    return struct.unpack_from("<h", v, i)[0]


def _u32(v: bytes, i: int) -> int:
    return struct.unpack_from("<I", v, i)[0]


def ieee11073_float(v: bytes, i: int) -> Optional[float]:
    raw = _u32(v, i)
    mantissa = raw & 0x00FFFFFF
    if mantissa in (0x007FFFFF, 0x00800000, 0x007FFFFE):
        return None
    if mantissa & 0x00800000:
        mantissa -= 0x01000000
    exponent = struct.unpack("b", bytes([(raw >> 24) & 0xFF]))[0]
    return mantissa * (10.0 ** exponent)


def appearance_name(value: int) -> str:
    return APPEARANCE.get(value >> 6, f"Category {value >> 6}")


def decode_known(uuid: str, v: bytes) -> Optional[str]:
    """Readable value for standard characteristics, or None."""
    if not v:
        return None
    sid = short_id(uuid)
    try:
        if sid in STRING_CHARS:
            return v.decode("utf-8", errors="replace").rstrip("\x00")
        if sid == "2A19":
            return f"{v[0]}%"
        if sid == "2A07":
            return f"{struct.unpack('b', v[:1])[0]} dBm"
        if sid == "2A01" and len(v) >= 2:
            return appearance_name(_u16(v, 0))
        if sid == "2A38":
            return BODY_LOCATIONS[v[0]] if v[0] < len(BODY_LOCATIONS) else "Unknown"
        if sid == "2A37":
            flags = v[0]
            wide = flags & 0x01
            bpm = _u16(v, 1) if wide else v[1]
            contact = {2: ", no skin contact", 3: ", skin contact"}.get((flags >> 1) & 0x03, "")
            return f"{bpm} bpm{contact}"
        if sid == "2A1C" and len(v) >= 5:
            value = ieee11073_float(v, 1)
            if value is None:
                return "invalid"
            return f"{value:.2f} {'°F' if v[0] & 0x01 else '°C'}"
        if sid == "2A6E" and len(v) >= 2:
            return f"{_s16(v, 0) / 100:.2f} °C"
        if sid == "2A6F" and len(v) >= 2:
            return f"{_u16(v, 0) / 100:.2f} %"
        if sid == "2A6D" and len(v) >= 4:
            return f"{_u32(v, 0) / 1000:.1f} hPa"
        if sid == "2A50" and len(v) >= 7:
            return (f"Vendor 0x{_u16(v, 1):04X} (source {v[0]}), product 0x{_u16(v, 3):04X}, "
                    f"version 0x{_u16(v, 5):04X}")
    except (IndexError, struct.error):
        return None
    return None


def format_value(uuid: str, v: bytes) -> str:
    if not v:
        return "(empty)"
    known = decode_known(uuid, v)
    h = v.hex().upper()
    if known is not None:
        return f"{known}  [{h}]"
    if all(32 <= b < 127 for b in v):
        return f'"{v.decode("ascii")}"  [{h}]'
    return h


# --------------------------------------------------------------------------- beacons
def _uuid_from(b: bytes) -> str:
    h = b.hex().upper()
    return f"{h[0:8]}-{h[8:12]}-{h[12:16]}-{h[16:20]}-{h[20:32]}"


def _format_uptime(seconds: float) -> str:
    s = int(seconds)
    d, h, m = s // 86400, (s % 86400) // 3600, (s % 3600) // 60
    if d:
        return f"{d}d {h}h {m}m"
    if h:
        return f"{h}h {m}m"
    return f"{m}m {s % 60}s"


def parse_beacon(manufacturer_data: Dict[int, bytes],
                 service_data: Dict[str, bytes]) -> Optional[Tuple[str, List[Tuple[str, str]]]]:
    """Returns (kind, [(field, value), ...]) for iBeacon, AltBeacon and Eddystone frames."""
    for company, m in (manufacturer_data or {}).items():
        if company == 0x004C and len(m) >= 23 and m[0] == 0x02 and m[1] == 0x15:
            major, minor = struct.unpack(">HH", m[18:22])
            power = struct.unpack("b", m[22:23])[0]
            return "iBeacon", [("UUID", _uuid_from(m[2:18])), ("Major", str(major)),
                               ("Minor", str(minor)), ("Power at 1 m", f"{power} dBm")]
        if len(m) >= 24 and m[0] == 0xBE and m[1] == 0xAC:
            ref = struct.unpack("b", m[22:23])[0]
            return "AltBeacon", [("Beacon ID", m[2:22].hex().upper()),
                                 ("Reference RSSI", f"{ref} dBm"), ("Company", f"0x{company:04X}")]
    e = None
    for key, value in (service_data or {}).items():
        if short_id(key) == "FEAA":
            e = value
    if not e:
        return None
    frame = e[0]
    if frame == 0x00 and len(e) >= 18:
        tx = struct.unpack("b", e[1:2])[0]
        return "Eddystone-UID", [("Namespace", e[2:12].hex().upper()), ("Instance", e[12:18].hex().upper()),
                                 ("Tx power at 0 m", f"{tx} dBm")]
    if frame == 0x10 and len(e) >= 3:
        tx = struct.unpack("b", e[1:2])[0]
        url = URL_SCHEMES[e[2]] if e[2] < len(URL_SCHEMES) else ""
        for c in e[3:]:
            url += URL_EXPANSIONS[c] if c < len(URL_EXPANSIONS) else (chr(c) if 0x21 <= c <= 0x7E else "")
        return "Eddystone-URL", [("URL", url), ("Tx power at 0 m", f"{tx} dBm")]
    if frame == 0x20 and len(e) >= 14:
        mv, = struct.unpack(">H", e[2:4])
        raw_t, = struct.unpack(">h", e[4:6])
        adv, secs = struct.unpack(">II", e[6:14])
        return "Eddystone-TLM", [
            ("Battery", f"{mv / 1000:.2f} V" if mv else "n/a"),
            ("Temperature", "n/a" if raw_t == -32768 else f"{raw_t / 256:.1f} °C"),
            ("Packets sent", str(adv)), ("Uptime", _format_uptime(secs / 10)),
        ]
    return None


def estimate_interval_ms(timestamps: List[float]) -> Optional[int]:
    """Typical gap between advertisements (median), from arrival times in seconds."""
    if len(timestamps) < 4:
        return None
    ts = sorted(timestamps)
    gaps = sorted(int((b - a) * 1000) for a, b in zip(ts, ts[1:]))
    gaps = [g for g in gaps if 5 <= g <= 20000]
    if len(gaps) < 3:
        return None
    return gaps[len(gaps) // 2]


def signal_trend(readings: List[Tuple[float, int]], now: float, window: float = 3.0,
                 threshold: float = 2.0) -> str:
    """'WARMER', 'COLDER' or 'STEADY' by comparing the last few seconds with the few before."""
    recent = [r for t, r in readings if now - t <= window]
    earlier = [r for t, r in readings if window < now - t <= window * 2]
    if len(recent) < 2 or len(earlier) < 2:
        return "STEADY"
    diff = sum(recent) / len(recent) - sum(earlier) / len(earlier)
    if diff >= threshold:
        return "WARMER"
    if diff <= -threshold:
        return "COLDER"
    return "STEADY"
