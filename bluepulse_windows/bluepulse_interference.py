"""
Blue Pulse Desktop - interference sources: what is disturbing Bluetooth nearby, how to find it, how to fix it
Copyright (C) 2026 Christopher Ferguson

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

The same rules as the Android app (domain/InterferenceSources.kt), so both rank sources alike.
No GUI imports here, so it can be tested on any computer.
"""
import re
import statistics
import subprocess
import sys
import threading
from dataclasses import dataclass, field
from typing import Dict, List, Optional, Set, Tuple

# ============================================================================ inputs


@dataclass
class WifiAp:
    bssid: str
    ssid: str
    frequency_mhz: int
    rssi: int
    width_mhz: int = 20
    center_mhz: Optional[int] = None
    channel_utilization: Optional[int] = None  # 0-100 %, from the BSS Load element
    station_count: Optional[int] = None
    last_seen: float = 0.0  # seconds (time.time()); 0 = unknown

    def __post_init__(self):
        if self.center_mhz is None:
            self.center_mhz = self.frequency_mhz

    @property
    def channel(self) -> int:
        return channel_of(self.frequency_mhz)

    @property
    def is_24ghz(self) -> bool:
        return 2400 <= self.frequency_mhz <= 2500

    @property
    def low_mhz(self) -> int:
        return self.center_mhz - self.width_mhz // 2

    @property
    def high_mhz(self) -> int:
        return self.center_mhz + self.width_mhz // 2

    @property
    def display_name(self) -> str:
        return self.ssid.strip() or "Hidden network"


@dataclass
class OwnWifiLink:
    ssid: Optional[str]
    bssid: Optional[str]
    frequency_mhz: int
    rssi: Optional[int]

    @property
    def is_24ghz(self) -> bool:
        return 2400 <= self.frequency_mhz <= 2500


@dataclass
class BleEmitter:
    address: str
    name: str
    rssi: int
    adv_interval_ms: Optional[int]
    classic: bool = False
    maker: Optional[str] = None


@dataclass
class ReceptionSecond:
    epoch_sec: int
    packets: int
    rssi_sum: int
    devices: Set[int]
    valid: bool = True


BLE_ADVERTISING = [(37, 2402), (38, 2426), (39, 2480)]
CLEAN_CHANNELS = [1, 6, 11]


def channel_of(freq: int) -> int:
    if freq == 2484:
        return 14
    if 2412 <= freq <= 2472:
        return (freq - 2407) // 5
    if 5000 <= freq <= 5895:
        return (freq - 5000) // 5
    if 5925 <= freq <= 7125:
        return (freq - 5950) // 5
    return 0


def frequency_of_24(channel: int) -> int:
    return 2484 if channel == 14 else 2407 + channel * 5


def band_label(freq: int) -> str:
    return "2.4 GHz" if freq < 3000 else ("5 GHz" if freq < 5925 else "6 GHz")


# ============================================================================ reception

class ReceptionMeter:
    """Packets heard per second. Microwaves, USB 3 gear and wireless cameras don't show up in any scan,
    but while they run the PC suddenly hears far fewer packets from devices that are still there."""

    def __init__(self, keep_seconds: int = 600):
        self.keep = keep_seconds
        self._lock = threading.Lock()
        self._bucket = -1
        self._packets = 0
        self._rssi_sum = 0
        self._devices: Set[int] = set()
        self._history: List[ReceptionSecond] = []
        self._valid_now = True  # what the last tick said; seconds closed by an arriving packet use it too

    def record(self, address: str, rssi: int, now: float):
        sec = int(now)
        with self._lock:
            if self._bucket < 0:
                self._bucket = sec
            if sec != self._bucket:
                self._close_until(sec, self._valid_now)
            self._packets += 1
            self._rssi_sum += rssi
            self._devices.add(hash(address))

    def tick(self, now: float, valid: bool):
        sec = int(now)
        with self._lock:
            self._valid_now = valid
            if self._bucket < 0:
                self._bucket = sec
                return
            if sec > self._bucket:
                self._close_until(sec, valid)

    def history(self) -> List[ReceptionSecond]:
        with self._lock:
            return list(self._history)

    def restart(self):
        with self._lock:
            self._bucket = -1
            self._packets = 0
            self._rssi_sum = 0
            self._devices = set()

    def reset(self):
        with self._lock:
            self._history = []
        self.restart()

    def _close_until(self, sec: int, valid: bool):
        s = self._bucket
        while s < sec and s < self._bucket + 5:  # long gaps mean the scan wasn't running
            if s == self._bucket:
                self._history.append(ReceptionSecond(s, self._packets, self._rssi_sum, set(self._devices), valid))
            else:
                self._history.append(ReceptionSecond(s, 0, 0, set(), valid))
            s += 1
        if len(self._history) > self.keep:
            del self._history[:len(self._history) - self.keep]
        self._bucket = sec
        self._packets = 0
        self._rssi_sum = 0
        self._devices = set()


@dataclass
class ReceptionBurst:
    start: float
    end: float
    loss_percent: int
    ongoing: bool

    @property
    def duration_sec(self) -> int:
        return int(self.end - self.start)


@dataclass
class ReceptionNow:
    packets_per_second: float
    normal_per_second: float

    @property
    def percent_of_normal(self) -> int:
        return max(0, min(200, round(self.packets_per_second / self.normal_per_second * 100)))


WARMUP_SECONDS = 20
BASELINE_SECONDS = 60
MIN_BASELINE = 6.0
DROP_RATIO = 0.45
MIN_BURST_SECONDS = 3
RETURN_RATIO = 0.5
WALKED_AWAY_DB = 8.0


def _baseline(v: List[ReceptionSecond], index: int) -> float:
    window = [s.packets for s in v[max(0, index - BASELINE_SECONDS):index]]
    return float(statistics.median(window)) if window else 0.0


def _mean_rssi(seconds: List[ReceptionSecond]) -> Optional[float]:
    packets = sum(s.packets for s in seconds)
    return None if packets == 0 else sum(s.rssi_sum for s in seconds) / packets


def detect_bursts(history: List[ReceptionSecond], now: float) -> List[ReceptionBurst]:
    """Stretches where reception fell below about half of normal for 3 s or more and the same devices
    were heard again afterwards (so they didn't just leave). Much weaker packets during the drop mean the
    computer was carried away from the devices, so that doesn't count."""
    v = [s for s in history if s.valid]
    if len(v) < WARMUP_SECONDS + MIN_BURST_SECONDS:
        return []
    out: List[ReceptionBurst] = []
    i = WARMUP_SECONDS
    while i < len(v):
        base = _baseline(v, i)
        if base < MIN_BASELINE or v[i].packets >= DROP_RATIO * base:
            i += 1
            continue
        limit = DROP_RATIO * base
        end = j = i
        while j + 1 < len(v) and v[j + 1].epoch_sec - v[j].epoch_sec <= 2:
            if v[j + 1].packets < limit:
                j += 1
                end = j
            elif j + 2 < len(v) and v[j + 2].packets < limit and v[j + 2].epoch_sec - v[j + 1].epoch_sec <= 2:
                j += 2  # one good second inside a burst doesn't end it
                end = j
            else:
                break
        length = v[end].epoch_sec - v[i].epoch_sec + 1
        if length >= MIN_BURST_SECONDS:
            run = v[i:end + 1]
            loss = max(0, min(100, round((1 - statistics.mean(s.packets for s in run) / base) * 100)))
            before = v[max(0, i - 10):i]
            after = [s for s in v[end + 1:end + 11] if s.epoch_sec <= v[end].epoch_sec + 12]
            b_rssi, r_rssi = _mean_rssi(before), _mean_rssi(run)
            walked_away = b_rssi is not None and r_rssi is not None and r_rssi < b_rssi - WALKED_AWAY_DB
            ongoing = not after and int(now) - v[end].epoch_sec <= 3
            before_devices = set().union(*(s.devices for s in before)) if before else set()
            returned = None
            if len(after) >= 3 and before_devices:
                after_devices = set().union(*(s.devices for s in after))
                returned = len(before_devices & after_devices) / len(before_devices)
            if not walked_away and (ongoing or (returned is not None and returned >= RETURN_RATIO)):
                out.append(ReceptionBurst(float(v[i].epoch_sec), float(v[end].epoch_sec + 1), loss, ongoing))
        i = end + 1
    return out


def reception_now(history: List[ReceptionSecond], now: float) -> Optional[ReceptionNow]:
    v = [s for s in history if s.valid]
    if len(v) < WARMUP_SECONDS or int(now) - v[-1].epoch_sec > 5:
        return None
    recent = v[-3:]
    normal = _baseline(v, len(v) - 3)
    if normal < 3.0:
        return None
    return ReceptionNow(statistics.mean(s.packets for s in recent), normal)


# ============================================================================ outputs

KIND_LABELS = {"own_wifi": "Your Wi-Fi", "wifi": "Wi-Fi", "bluetooth": "Bluetooth",
               "crowd": "Bluetooth crowd", "bursts": "Unseen source"}
KIND_ORDER = ["own_wifi", "wifi", "bluetooth", "crowd", "bursts"]
ACTION_LABELS = {"wifi_settings": "Open Wi-Fi settings", "router": "Open router settings",
                 "trust": "Mark as mine"}


def impact_of(score: int) -> str:
    return "HIGH" if score >= 60 else ("MEDIUM" if score >= 30 else "LOW")


@dataclass
class InterferenceSource:
    id: str
    kind: str
    title: str
    detail: str
    score: int
    fixes: List[str]
    find: Optional[Tuple[str, str]]  # ("bluetooth", address) | ("wifi", bssid) | ("reception", "")
    actions: List[str] = field(default_factory=list)

    @property
    def impact(self) -> str:
        return impact_of(self.score)


@dataclass
class SourcesReport:
    level: str
    headline: str
    sources: List[InterferenceSource]
    wifi24: List[WifiAp]
    bluetooth_count: int
    best_channel: Optional[int]
    channel_load: Dict[int, float]
    reception: Optional[ReceptionNow]
    bursts: List[ReceptionBurst]
    own: Optional[OwnWifiLink]
    own_bssids: Set[str]


UNKNOWN_SSID = "<unknown ssid>"
HIDDEN_BSSID = "02:00:00:00:00:00"
WIFI_STALE_S = 180
BURST_WINDOW_S = 600

UNSEEN_SUSPECTS = [
    ("Microwave oven",
     "Leaks 2.4 GHz energy while it runs. Keep Bluetooth gear a few meters away, out of line with the door. "
     "If it knocks out Wi-Fi and Bluetooth across the house, have the door seal checked."),
    ("USB 3 ports, hubs, docks and drives",
     "Give off noise in the 2.4 GHz band. Plug Bluetooth dongles and mouse/keyboard receivers into a USB 2 port, "
     "or use a short USB extension cable to move them away from USB 3 gear."),
    ("Wireless cameras, video senders and baby monitors",
     "Many stream video non-stop on 2.4 GHz. Switch them to 5 GHz if they can, or move them away from your "
     "Bluetooth devices."),
    ("Wireless mice, keyboards and game controllers with USB receivers",
     "They share the band too. Keep each receiver close to its device, using a USB extension cable if needed."),
    ("Cordless phones marked 2.4 GHz",
     "Older models share the band. DECT 6.0 phones use 1.9 GHz and don't interfere."),
    ("Things in the way",
     "Bodies, metal, mirrors, fish tanks and walls weaken Bluetooth, which makes any interference worse. "
     "A PC under a metal desk or behind the monitor hears Bluetooth worse; a USB extension cable can lift the dongle into the open."),
]


def format_seconds(seconds: int) -> str:
    return f"{seconds} s" if seconds < 90 else f"{round(seconds / 60)} min"


# ============================================================================ analyzer

def wifi_score(ap: WifiAp) -> int:
    """0-100. A strong, wide, busy 2.4 GHz network next to you scores high; a faint neighbor scores low."""
    if not ap.is_24ghz:
        return 0
    strength = min(1.0, max(0.0, (ap.rssi + 85) / 40.0))
    width = 1.7 if ap.width_mhz >= 40 else 1.0
    busy = 0.5 + max(0, min(100, ap.channel_utilization)) / 100.0 * 1.5 if ap.channel_utilization is not None else 1.0
    return max(0, min(100, round(strength * width * busy * 65)))


def ble_score(d: BleEmitter) -> int:
    """0-45. One Bluetooth device only uses a sliver of airtime, so on its own it never ranks as high."""
    strength = min(1.0, max(0.0, (d.rssi + 90) / 50.0))
    if d.classic:
        chatter = 0.4
    elif d.adv_interval_ms and d.adv_interval_ms > 0:
        chatter = min(1.0, (30.0 / d.adv_interval_ms) ** 0.45)
    else:
        chatter = 0.3
    return round(strength * chatter * 45)


def _covers_advertising(ap: WifiAp) -> bool:
    return any(f - 1 > ap.low_mhz and f + 1 < ap.high_mhz for _, f in BLE_ADVERTISING)


def _normalized(ssid: Optional[str]) -> Optional[str]:
    if ssid is None:
        return None
    s = "".join(c for c in ssid.lower() if c.isalnum())
    for suffix in ("5ghz", "24ghz", "5g", "24g", "2g"):
        if s.endswith(suffix):
            s = s[:-len(suffix)]
            break
    return s or None


def _channel_load(others: List[WifiAp]) -> Dict[int, float]:
    out = {}
    for ch in CLEAN_CHANNELS:
        center = frequency_of_24(ch)
        total = 0.0
        for ap in others:
            overlap = max(0, min(center + 10, ap.high_mhz) - max(center - 10, ap.low_mhz))
            strength = min(1.0, max(0.0, (ap.rssi + 90) / 45.0))
            busy = 0.5 + ap.channel_utilization / 100.0 * 1.5 if ap.channel_utilization is not None else 1.0
            total += overlap / 20.0 * strength * busy
        out[ch] = total
    return out


def _best_channel(load: Dict[int, float], current: Optional[int]) -> Optional[int]:
    if not load:
        return None
    low = min(load.values())
    candidates = [ch for ch, v in load.items() if v - low < 0.05]
    return current if current in candidates else min(candidates)


def _find_connected(link: OwnWifiLink, wifi: List[WifiAp]) -> Optional[WifiAp]:
    bssid = (link.bssid or "").lower()
    if bssid and bssid != HIDDEN_BSSID:
        for ap in wifi:
            if ap.bssid.lower() == bssid:
                return ap
    ssid = link.ssid if link.ssid and link.ssid != UNKNOWN_SSID else None
    if not ssid:
        return None
    matches = [ap for ap in wifi if ap.ssid == ssid and ap.frequency_mhz == link.frequency_mhz]
    return max(matches, key=lambda a: a.rssi) if matches else None


def _link_name(link: OwnWifiLink, connected: Optional[WifiAp]) -> Optional[str]:
    if link.ssid and link.ssid != UNKNOWN_SSID:
        return link.ssid
    return connected.ssid if connected else None


def _wifi_fixes(ap: WifiAp, mine: bool, best: Optional[int]) -> List[str]:
    out = []
    if mine:
        out.append("Put phones, laptops and TVs on your router's 5 GHz network so less traffic shares the band with Bluetooth.")
        if ap.width_mhz >= 40:
            out.append(f"In the router's settings, set the 2.4 GHz channel width to 20 MHz. At {ap.width_mhz} MHz it covers about half of the band Bluetooth hops across.")
        if best is not None and best != ap.channel:
            out.append(f"Set its 2.4 GHz channel to {best}, the quietest here (it's on {ap.channel} now).")
        out.append("If nothing in your home needs 2.4 GHz, you can turn that band off. Many smart plugs and cameras do need it, so check first.")
        out.append("Keep the router at least 1–2 m (3–6 ft) from Bluetooth speakers, headphones and the PC's Bluetooth adapter.")
    else:
        out.append("Click Find and carry a laptop around to see which way it is, then move your Bluetooth gear away from that side, or closer to each other.")
        if ap.width_mhz >= 40:
            out.append(f"It uses a {ap.width_mhz} MHz-wide channel, which covers about half of the band Bluetooth hops across. If it's yours, set its 2.4 GHz channel width to 20 MHz.")
        if best is not None and best != ap.channel:
            out.append(f"If it's yours, move it to channel {best}, the quietest here. If it's a neighbor's, put your own router on channel {best} to stay clear of it.")
        out.append("If it's yours, connect what you can to its 5 GHz band instead.")
    return out


def _ble_fixes(d: BleEmitter, pps: Optional[float]) -> List[str]:
    out = ["Click Find to track it with Warmer/Colder in the Finder tab (carry a laptop toward it).",
           "If it's yours and you aren't using it, switch it off, or move it away from the device that's having trouble."]
    if d.classic:
        out.append("It's in pairing (discoverable) mode, so it answers every scan. Take it out of pairing mode once it's paired.")
    if pps is not None and pps >= 10:
        out.append(f"It sends about {round(pps)} packets a second. If it's a beacon you control, set its advertising interval to 500–1000 ms; that also saves battery.")
    out.append("If it's yours and causing no trouble, click Mark as mine and Blue Pulse will leave it out.")
    return out


def analyze(bluetooth: List[BleEmitter], wifi: List[WifiAp], own: Optional[OwnWifiLink],
            reception: List[ReceptionSecond], now: float, device_word: str = "PC") -> SourcesReport:
    fresh = [ap for ap in wifi if ap.last_seen == 0 or now - ap.last_seen <= WIFI_STALE_S]
    wifi24 = sorted((ap for ap in fresh if ap.is_24ghz), key=lambda a: a.rssi, reverse=True)
    connected = _find_connected(own, fresh) if own else None

    own_bssids: Set[str] = set()
    if own:
        if connected:
            own_bssids.add(connected.bssid)
        name = _normalized(_link_name(own, connected))
        if name:
            own_bssids.update(ap.bssid for ap in fresh if _normalized(ap.ssid) == name)

    load = _channel_load([ap for ap in wifi24 if ap.bssid not in own_bssids])
    others_around = any(ap.bssid not in own_bssids and wifi_score(ap) > 0 for ap in wifi24)
    current = connected.channel if connected and connected.is_24ghz else None
    best = _best_channel(load, current) if others_around else None
    bursts = [b for b in detect_bursts(reception, now) if now - b.end <= BURST_WINDOW_S]
    now_rx = reception_now(reception, now)

    sources: List[InterferenceSource] = []

    # ---- This computer's own Wi-Fi link
    own_ap_handled = None
    if own and own.is_24ghz:
        name = _normalized(_link_name(own, connected))
        sibling = None
        if name:
            fives = [ap for ap in fresh if not ap.is_24ghz and _normalized(ap.ssid) == name]
            sibling = max(fives, key=lambda a: a.rssi) if fives else None
        ap_score = wifi_score(connected) if connected else 0
        width = connected.width_mhz if connected else 20
        channel = connected.channel if connected else channel_of(own.frequency_mhz)
        own_ap_handled = connected.bssid if connected else None
        shown = _link_name(own, connected)
        parts = [f"Channel {channel}"]
        rssi = connected.rssi if connected else own.rssi
        if rssi is not None:
            parts.append(f"{rssi} dBm")
        if width >= 40:
            parts.append(f"{width} MHz wide")
        if connected and connected.channel_utilization is not None:
            parts.append(f"{connected.channel_utilization}% busy")
        fixes = []
        if sibling:
            fixes.append(f"Connect this {device_word} to “{sibling.display_name}” ({band_label(sibling.frequency_mhz)}) instead. It's the same router on a band Bluetooth doesn't use.")
        else:
            fixes.append(f"Connect this {device_word} to a 5 GHz network if your router has one (often the same name ending in 5G). Bluetooth doesn't use 5 GHz.")
        if width >= 40:
            fixes.append(f"In your router's settings, set the 2.4 GHz channel width to 20 MHz. At {width} MHz it covers about half of the band Bluetooth hops across.")
        if best is not None and best != channel:
            fixes.append(f"Set your router's 2.4 GHz channel to {best}, the quietest here (it's on {channel} now).")
        fixes.append("Many laptop Wi-Fi cards have a \"Preferred Band\" setting (Device Manager › network adapter › Advanced). Set it to 5 GHz.")
        fixes.append("To test it: turn Wi-Fi off for a minute, or plug in an Ethernet cable. If the Bluetooth trouble stops, Wi-Fi was the cause.")
        sources.append(InterferenceSource(
            id="own-wifi", kind="own_wifi",
            title=f"This {device_word}'s Wi-Fi is on 2.4 GHz" + (f" (“{shown}”)" if shown else ""),
            detail=" · ".join(parts) + f". Wi-Fi and Bluetooth often share this {device_word}'s radio chip and antenna, and take turns on the same band.",
            score=min(100, max(65 + (10 if width >= 40 else 0), ap_score)),
            fixes=fixes,
            find=("wifi", connected.bssid) if connected else None,
            actions=["wifi_settings", "router"]))

    # ---- Wi-Fi networks on 2.4 GHz
    for ap in wifi24:
        if ap.bssid == own_ap_handled:
            continue
        score = wifi_score(ap)
        if score < 8:
            continue
        mine = ap.bssid in own_bssids
        parts = [f"{ap.rssi} dBm", f"channel {ap.channel}"]
        if ap.width_mhz >= 40:
            parts.append(f"{ap.width_mhz} MHz wide")
        if ap.channel_utilization is not None:
            parts.append(f"{ap.channel_utilization}% busy")
        if ap.station_count:
            parts.append(f"{ap.station_count} device{'' if ap.station_count == 1 else 's'} on it")
        if _covers_advertising(ap):
            parts.append("overlaps a Bluetooth pairing channel")
        sources.append(InterferenceSource(
            id=f"wifi:{ap.bssid}", kind="wifi",
            title=f"Your router's 2.4 GHz network “{ap.display_name}”" if mine else f"Wi-Fi “{ap.display_name}”",
            detail=" · ".join(parts), score=score, fixes=_wifi_fixes(ap, mine, best),
            find=("wifi", ap.bssid), actions=["router"] if mine else []))

    # ---- Individual Bluetooth devices
    scored = sorted(((d, ble_score(d)) for d in bluetooth), key=lambda x: x[1], reverse=True)
    for d, score in [x for x in scored if x[1] >= 12][:6]:
        pps = 1000.0 / d.adv_interval_ms if d.adv_interval_ms and d.adv_interval_ms > 0 else None
        parts = [f"{d.rssi} dBm"]
        if pps is not None:
            n = max(1, round(pps))
            parts.append(f"sends about {n} packet{'' if n <= 1 else 's'} a second")
        if d.classic:
            parts.append("classic Bluetooth, in pairing mode")
        if d.maker:
            parts.append(d.maker)
        sources.append(InterferenceSource(
            id=f"ble:{d.address}", kind="bluetooth", title=d.name, detail=" · ".join(parts), score=score,
            fixes=_ble_fixes(d, pps), find=("bluetooth", d.address), actions=["trust"]))

    # ---- The crowd as a whole
    le = [d for d in bluetooth if not d.classic]
    estimated = sum(1000.0 / d.adv_interval_ms if d.adv_interval_ms and d.adv_interval_ms > 0 else 4.0 for d in le)
    pps = now_rx.normal_per_second if now_rx and now_rx.normal_per_second > 0 else estimated
    if len(le) >= 10 or pps >= 120:
        loudest = ", ".join(d.name for d, _ in [x for x in scored if not x[0].classic][:3])
        sources.append(InterferenceSource(
            id="crowd", kind="crowd", title=f"{len(le)} Bluetooth devices nearby",
            detail=f"Together they send about {round(pps)} packets a second on the three channels used for finding and pairing."
                   + (f" Busiest: {loudest}." if loudest else ""),
            score=max(0, min(75, round(pps / 8))),
            fixes=["A crowd mostly slows down finding and pairing devices. Once connected, headphones and keyboards hop across 37 other channels and usually ride it out.",
                   f"Pair new devices away from the crowd, or closer to the {device_word}.",
                   "Turn off Bluetooth on gadgets you aren't using, and mark your own devices as yours so Blue Pulse leaves them out.",
                   "Beacons you control: set their advertising interval to 500–1000 ms."],
            find=None))

    # ---- Things no scan can name
    if bursts:
        ongoing = any(b.ongoing for b in bursts)
        worst = max(b.loss_percent for b in bursts)
        longest = max(b.duration_sec for b in bursts)
        n = len(bursts)
        sources.append(InterferenceSource(
            id="bursts", kind="bursts",
            title="Interference happening right now" if ongoing else "Interference Blue Pulse can't name",
            detail=("Bluetooth reception just dropped sharply. " if ongoing else "")
                   + f"Reception fell {n} time{'' if n == 1 else 's'} in the last 10 minutes "
                     f"(worst: {worst}% of packets lost, longest {format_seconds(longest)}). The same devices were heard "
                     "again afterwards, so something blocked the band rather than devices leaving. Microwave ovens, "
                     "USB 3 gear and wireless cameras cause this, and no radio app can see them directly.",
            score=min(90, 40 + 10 * n + (15 if ongoing else 0)),
            fixes=["Think back: was a microwave running, or was a USB 3 drive, hub or dock in use, at those times?",
                   f"Click Reception meter and carry the {device_word} toward each suspect while it's running. Reception gets worse as you get closer to the culprit."]
                  + [f"{name}: {fix}" for name, fix in UNSEEN_SUSPECTS[:3]],
            find=("reception", "")))

    ranked = sorted(sources, key=lambda s: (-s.score, KIND_ORDER.index(s.kind)))
    highs = sum(1 for s in ranked if s.impact == "HIGH")
    top = ranked[0].score if ranked else 0
    if top >= 80 or highs >= 2:
        level = "SEVERE"
    elif highs >= 1:
        level = "HIGH"
    elif top >= 30:
        level = "MEDIUM"
    else:
        level = "LOW"
    if not ranked:
        headline = "Nothing nearby looks likely to disturb Bluetooth."
    elif ranked[0].impact == "LOW":
        headline = f"Only minor sources nearby. The biggest is {ranked[0].title}."
    else:
        headline = f"Biggest source: {ranked[0].title}."

    return SourcesReport(level, headline, ranked, wifi24, len(bluetooth), best, load, now_rx, bursts, own, own_bssids)


# ============================================================================ Windows Wi-Fi (netsh)

def quality_to_dbm(quality: int) -> int:
    """Windows reports signal as 0-100 %; it maps -100 dBm to 0 % and -50 dBm to 100 %."""
    return int(round(quality / 2 - 100))


def _freq(band: Optional[float], channel: int) -> int:
    if band is None:
        band = 2.4 if channel <= 14 else 5.0
    if band < 3:
        return frequency_of_24(channel)
    if band < 5.9:
        return 5000 + channel * 5
    return 5950 + channel * 5


def parse_netsh_networks(text: str, now: float = 0.0) -> List[WifiAp]:
    """Parses `netsh wlan show networks mode=bssid` (English Windows 10/11)."""
    aps: List[WifiAp] = []
    ssid = ""
    cur: Optional[dict] = None

    def flush():
        if cur and cur.get("channel"):
            q = cur.get("signal", 0)
            aps.append(WifiAp(cur["bssid"], cur["ssid"], _freq(cur.get("band"), cur["channel"]), quality_to_dbm(q),
                              channel_utilization=cur.get("util"), station_count=cur.get("stations"), last_seen=now))

    for raw in text.splitlines():
        line = raw.strip()
        m = re.match(r"^SSID\s+\d+\s*:\s?(.*)$", line)
        if m:
            flush()
            cur = None
            ssid = m.group(1).strip()
            continue
        m = re.match(r"^BSSID\s+\d+\s*:\s*([0-9A-Fa-f]{2}(?::[0-9A-Fa-f]{2}){5})", line)
        if m:
            flush()
            cur = {"bssid": m.group(1).lower(), "ssid": ssid}
            continue
        if cur is None:
            continue
        m = re.match(r"^Signal\s*:\s*(\d+)\s*%", line)
        if m:
            cur["signal"] = int(m.group(1))
            continue
        m = re.match(r"^Band\s*:\s*([\d.]+)\s*GHz", line)
        if m:
            cur["band"] = float(m.group(1))
            continue
        m = re.match(r"^Channel\s*:\s*(\d+)\s*$", line)
        if m:
            cur["channel"] = int(m.group(1))
            continue
        m = re.match(r"^Connected Stations\s*:\s*(\d+)", line)
        if m:
            cur["stations"] = int(m.group(1))
            continue
        m = re.match(r"^Channel Utilization\s*:\s*(\d+)(?:\s*\((\d+)\s*%\))?", line)
        if m:
            cur["util"] = int(m.group(2)) if m.group(2) else round(int(m.group(1)) * 100 / 255)
            continue
    flush()
    return aps


def parse_netsh_interfaces(text: str) -> Optional[OwnWifiLink]:
    """The first connected interface from `netsh wlan show interfaces`."""
    blocks = re.split(r"\n\s*\n(?=\s*Name\s*:)", text)
    for block in blocks:
        fields: Dict[str, str] = {}
        for raw in block.splitlines():
            m = re.match(r"^\s*([A-Za-z][A-Za-z ()/.-]*?)\s*:\s?(.*)$", raw)
            if m:
                fields.setdefault(m.group(1).strip().lower(), m.group(2).strip())
        if fields.get("state", "").lower() != "connected":
            continue
        try:
            channel = int(fields.get("channel", "0"))
        except ValueError:
            continue
        band = None
        bm = re.match(r"([\d.]+)\s*GHz", fields.get("band", ""))
        if bm:
            band = float(bm.group(1))
        sm = re.match(r"(\d+)\s*%", fields.get("signal", ""))
        bssid = fields.get("ap bssid") or fields.get("bssid")
        return OwnWifiLink(ssid=fields.get("ssid") or None, bssid=bssid.lower() if bssid else None,
                           frequency_mhz=_freq(band, channel),
                           rssi=quality_to_dbm(int(sm.group(1))) if sm else None)
    return None


def netsh_needs_location(text: str) -> bool:
    """Windows 11 24H2 and later only show Wi-Fi networks to apps once Location services are on."""
    t = text.lower()
    return "location" in t and ("permission" in t or "privacy" in t)


def parse_default_gateway(route_print: str) -> Optional[str]:
    """The default gateway (your router) from `route print -4`; the table layout doesn't depend on language."""
    for line in route_print.splitlines():
        m = re.match(r"^\s*0\.0\.0\.0\s+0\.0\.0\.0\s+(\d+\.\d+\.\d+\.\d+)\s", line)
        if m:
            return m.group(1)
    return None


def run_quiet(args: List[str], timeout: float = 8.0) -> Optional[str]:
    """Runs a console command without flashing a window. None if it can't run (not Windows, no Wi-Fi)."""
    try:
        flags = 0x08000000 if sys.platform == "win32" else 0  # CREATE_NO_WINDOW
        out = subprocess.run(args, capture_output=True, timeout=timeout, creationflags=flags)
        return out.stdout.decode("oem" if sys.platform == "win32" else "utf-8", errors="replace")
    except (OSError, subprocess.SubprocessError, LookupError):
        return None
