"""
Blue Pulse tracker identification (no GUI or Bluetooth imports, so it can be tested on its own).
Copyright (C) 2026 Christopher Ferguson — GPL-3.0-or-later

Same rules as the Android app's TrackerDetectorEngine and FindMyBattery.
"""
from typing import Dict, List, Optional

APPLE_ID = 0x004C
SMART_TAG_UUID = "0000fd5a"
TILE_UUIDS = ("0000feed", "0000feec")
FIND_HUB_SERVICE = "0000feaa"   # shared with Eddystone; Find Hub uses frame types 0x40 / 0x41
DULT_SERVICE = "0000fcb2"       # cross-industry unwanted-tracker payload
LINK_LOSS_SERVICE = "00001803"  # key finders that beep when the phone walks away
KEY_FINDER_NAMES = ("itag", "keyfinder", "key finder", "key_finder")

APPLE = "Apple Find My"
SMART_TAG = "Samsung SmartTag"
TILE = "Tile"
FIND_HUB = "Google Find Hub"
KEY_FINDER = "Key finder"
UNKNOWN = "Unknown tracker"

BATTERY_LEVELS = ("Full", "Medium", "Low", "Very low")


def _service_data(service_data: Dict[str, bytes], prefix: str) -> Optional[bytes]:
    for key, value in (service_data or {}).items():
        if str(key).lower().startswith(prefix):
            return bytes(value)
    return None


def detect_tracker(name: str, manufacturer_data: Dict[int, bytes], uuids: List[str],
                   service_data: Optional[Dict[str, bytes]] = None) -> str:
    """The kind of tracker an advertisement comes from, or "" for an ordinary device."""
    lname = (name or "").lower()
    lower_uuids = [str(u).lower() for u in uuids]
    if "airtag" in lname:
        return APPLE
    if "smarttag" in lname or any(u.startswith(SMART_TAG_UUID) for u in lower_uuids):
        return SMART_TAG
    if "tile" in lname or any(u.startswith(t) for t in TILE_UUIDS for u in lower_uuids):
        return TILE
    feaa = _service_data(service_data, FIND_HUB_SERVICE)
    if feaa is not None and len(feaa) >= 2 and feaa[0] in (0x40, 0x41):
        return FIND_HUB
    apple = manufacturer_data.get(APPLE_ID) if manufacturer_data else None
    if apple and len(apple) > 0 and apple[0] == 0x12:  # Find My "offline finding" frame
        return APPLE
    if _service_data(service_data, DULT_SERVICE) is not None:
        return UNKNOWN
    if any(n in lname for n in KEY_FINDER_NAMES) or any(u.startswith(LINK_LOSS_SERVICE) for u in lower_uuids):
        return KEY_FINDER
    return ""


def find_my_battery(manufacturer_data: Dict[int, bytes]) -> str:
    """Rough battery level from an Apple Find My broadcast: the top two bits of its status byte.
    Returns "" when the advertisement doesn't carry one."""
    apple = manufacturer_data.get(APPLE_ID) if manufacturer_data else None
    if not apple or len(apple) < 3 or apple[0] != 0x12 or apple[1] < 1:
        return ""
    return BATTERY_LEVELS[(apple[2] >> 6) & 0x03]


def battery_is_low(level: str) -> bool:
    return level in ("Low", "Very low")
