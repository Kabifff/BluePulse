"""
Blue Pulse Desktop - 2.4 GHz Spectrum & BLE Diagnostic Tool for Windows
Copyright (C) 2026 Christopher Ferguson

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.
"""
import asyncio
import csv
import json
import math
import os
import queue
import sys
import threading
import time
from collections import deque
from dataclasses import dataclass, field
from datetime import datetime
from typing import Dict, List, Optional, Tuple

import customtkinter as ctk
from tkinter import filedialog, messagebox
from bleak import BleakClient, BleakScanner
from bleak.backends.device import BLEDevice
from bleak.backends.scanner import AdvertisementData

import bluepulse_ble as ble

try:
    import winsound  # Windows only
except ImportError:  # pragma: no cover - non-Windows dev machines
    winsound = None

APP_NAME = "Blue Pulse"
APP_VERSION = "1.1.1"

try:  # Written by the build script: "installed" or "portable"
    from bluepulse_flavor import FLAVOR
except ImportError:  # Running from source
    FLAVOR = "source"

ACTIVE_WINDOW_S = 15      # devices heard in the last 15 s count toward the spectrum report
FORGET_AFTER_S = 60       # devices silent for 60 s drop off the table
FAVORITE_ABSENT_S = 120   # a favorite counts as "back" after being gone this long
HISTORY_S = 120           # RSSI history kept per device
MEASURED_POWER = -59      # expected RSSI at 1 m, used for distance estimates

APPLE_ID = 0x004C
SMART_TAG_UUID = "0000fd5a"
TILE_UUIDS = ("0000feed", "0000feec")
SORT_OPTIONS = ["Signal", "Name", "Last seen", "First seen"]


# --------------------------------------------------------------------------- paths
def _is_writable(path: str) -> bool:
    try:
        os.makedirs(path, exist_ok=True)
        probe = os.path.join(path, ".write_test")
        with open(probe, "w", encoding="utf-8") as f:
            f.write("ok")
        os.remove(probe)
        return True
    except OSError:
        return False


def get_app_data_dir() -> str:
    """Portable: BluePulse_Data next to the EXE (runs cleanly off a USB drive).
    Installed: %LOCALAPPDATA%\\BluePulse, because Program Files is read-only."""
    local_app_data = os.path.join(
        os.environ.get("LOCALAPPDATA") or os.path.expanduser("~"), "BluePulse"
    )
    if FLAVOR == "installed":
        data_dir = local_app_data
    else:
        if getattr(sys, "frozen", False):
            base_dir = os.path.dirname(sys.executable)
        else:
            base_dir = os.path.dirname(os.path.abspath(__file__))
        data_dir = os.path.join(base_dir, "BluePulse_Data")
        if not _is_writable(data_dir):  # e.g. a read-only drive
            data_dir = local_app_data
    os.makedirs(data_dir, exist_ok=True)
    return data_dir


def resource_path(name: str) -> str:
    base = getattr(sys, "_MEIPASS", os.path.dirname(os.path.abspath(__file__)))
    return os.path.join(base, name)


DATA_DIR = get_app_data_dir()
CONFIG_FILE = os.path.join(DATA_DIR, "config.json")


def default_export_dir() -> str:
    if FLAVOR == "installed":
        docs = os.path.join(os.path.expanduser("~"), "Documents")
        if os.path.isdir(docs):
            return docs
    return DATA_DIR


# --------------------------------------------------------------------------- analysis
@dataclass
class SignalPoint:
    address: str
    name: str
    rssi: int
    estimated_distance_m: float
    tx_power: Optional[int]
    manufacturer_id: Optional[int]
    manufacturer_hex: str
    service_uuids: List[str]
    tracker: str
    last_seen: str
    last_seen_ts: float
    first_seen_ts: float
    seen_count: int = 1
    is_whitelisted: bool = False
    company: Optional[str] = None
    beacon: Optional[Tuple[str, List[Tuple[str, str]]]] = None
    interval_ms: Optional[int] = None
    has_name: bool = False
    ble_device: Optional[BLEDevice] = field(default=None, repr=False, compare=False)


def calculate_distance(rssi: int, measured_power: int = MEASURED_POWER) -> float:
    """Rough distance in meters. Advertised Tx power is a 0 m figure (often positive),
    so it is never used as the 1 m reference."""
    if rssi == 0:
        return -1.0
    if measured_power >= 0:
        measured_power = MEASURED_POWER
    ratio = rssi / float(measured_power)
    if ratio < 1.0:
        return round(math.pow(ratio, 10.0), 2)
    return round((0.89976) * math.pow(ratio, 7.7095) + 0.111, 2)


def detect_tracker(name: str, manufacturer_data: Dict[int, bytes], uuids: List[str]) -> str:
    lname = (name or "").lower()
    lower_uuids = [u.lower() for u in uuids]
    if "airtag" in lname:
        return "Apple Find My"
    if "smarttag" in lname or any(u.startswith(SMART_TAG_UUID) for u in lower_uuids):
        return "Samsung SmartTag"
    if "tile" in lname or any(u.startswith(t) for t in TILE_UUIDS for u in lower_uuids):
        return "Tile"
    apple = manufacturer_data.get(APPLE_ID)
    if apple and len(apple) > 0 and apple[0] == 0x12:  # Find My "offline finding" frame
        return "Apple Find My"
    return ""


def analyze_spectrum(devices: List[SignalPoint], now: Optional[float] = None) -> Dict:
    now = now or time.time()
    active = [d for d in devices if not d.is_whitelisted and now - d.last_seen_ts <= ACTIVE_WINDOW_S]
    if not active:
        return {
            "level": "CLEAR",
            "avg_rssi": 0.0,
            "variance": 0.0,
            "count": 0,
            "action": "Spectrum clear. No unwhitelisted 2.4 GHz BLE emitters active."
        }
    count = len(active)
    rssis = [d.rssi for d in active]
    avg_rssi = sum(rssis) / count
    variance = sum((r - avg_rssi) ** 2 for r in rssis) / count
    noisy = sum(1 for r in rssis if r > -55)

    if count > 25 or (variance > 100 and noisy > 6):
        level = "SEVERE"
        action = "High 2.4 GHz congestion. Check nearby USB 3.0 hubs, Wi-Fi APs, or dense BLE nodes."
    elif count > 15 or noisy > 3:
        level = "HIGH"
        action = "Multiple strong local transmitters detected near workstation."
    elif count > 6:
        level = "MODERATE"
        action = "Normal desktop/office background RF activity."
    else:
        level = "LOW"
        action = "Clean RF environment."

    return {
        "level": level,
        "avg_rssi": round(avg_rssi, 1),
        "variance": round(variance, 1),
        "count": count,
        "action": action
    }


LEVEL_COLORS = {
    "CLEAR": "#43A047", "LOW": "#43A047", "MODERATE": "#F9A825",
    "HIGH": "#EF6C00", "SEVERE": "#E53935", "IDLE": "gray60",
}


def beep(kind: str = "info"):
    if winsound is None:
        return
    try:
        winsound.MessageBeep(winsound.MB_ICONASTERISK if kind == "info" else winsound.MB_OK)
    except Exception:
        pass


# --------------------------------------------------------------------------- app
class BluePulseDesktopApp(ctk.CTk):
    def __init__(self):
        super().__init__()

        title_suffix = " (Portable)" if FLAVOR == "portable" else ""
        self.title(f"Blue Pulse Desktop{title_suffix} — 2.4 GHz BLE Spectrum & GATT Analyzer")
        self.geometry("1240x800")
        self.minsize(1040, 660)
        icon = resource_path("bluepulse.ico")
        if os.path.exists(icon):
            try:
                self.iconbitmap(icon)
            except Exception:
                pass

        self.config_data = self._load_config()
        ctk.set_appearance_mode(self.config_data.get("theme", "Dark"))
        ctk.set_default_color_theme("blue")

        self._lock = threading.Lock()
        self._ui_queue: "queue.Queue" = queue.Queue()
        self.devices: Dict[str, SignalPoint] = {}
        self.history: Dict[str, deque] = {}
        self.adv_times: Dict[str, deque] = {}
        self.whitelist: set = set(self.config_data.get("whitelist", []))
        self.favorites: Dict[str, dict] = dict(self.config_data.get("favorites", {}))
        self.session_seen: set = set()
        self.is_scanning = False
        self.scan_thread: Optional[threading.Thread] = None
        self.selected_address: Optional[str] = None
        self._device_buttons: Dict[str, ctk.CTkButton] = {}
        self._last_order: List[str] = []
        self._beep_finder = False
        self._last_new_alert = 0.0

        # One long-lived asyncio loop for GATT sessions, so a connection can stay open.
        self.gatt_loop = asyncio.new_event_loop()
        threading.Thread(target=self.gatt_loop.run_forever, daemon=True).start()
        self.client: Optional[BleakClient] = None
        self.gatt_address: Optional[str] = None
        self.gatt_chars: Dict[str, object] = {}
        self.gatt_values: Dict[str, bytes] = {}
        self.notifying: set = set()
        self.uart: Optional[Tuple[str, str, str, str]] = None

        self._build_ui()
        self.protocol("WM_DELETE_WINDOW", self._on_close)
        self.after(100, self._poll_queue)
        self.after(1000, self._tick)
        self.after(700, self._beep_tick)

    # ---------------------------------------------------------------- config
    def _load_config(self) -> dict:
        if os.path.exists(CONFIG_FILE):
            try:
                with open(CONFIG_FILE, "r", encoding="utf-8") as f:
                    return json.load(f)
            except Exception:
                pass
        return {"theme": "Dark", "oled": False, "whitelist": [], "favorites": {},
                "alert_favorites": True, "alert_new": False}

    def _save_config(self):
        self.config_data["whitelist"] = sorted(list(self.whitelist))
        self.config_data["favorites"] = self.favorites
        try:
            with open(CONFIG_FILE, "w", encoding="utf-8") as f:
                json.dump(self.config_data, f, indent=2)
        except OSError:
            pass

    def display_name(self, dev: SignalPoint) -> str:
        nick = (self.favorites.get(dev.address) or {}).get("nickname")
        return nick or dev.name

    # ---------------------------------------------------------------- layout
    def _build_ui(self):
        self.grid_columnconfigure(1, weight=1)
        self.grid_rowconfigure(0, weight=1)

        self.sidebar = ctk.CTkScrollableFrame(self, width=230, corner_radius=0)
        self.sidebar.grid(row=0, column=0, sticky="nsew")
        sb = self.sidebar
        r = 0

        ctk.CTkLabel(sb, text="BLUE PULSE", font=ctk.CTkFont(size=22, weight="bold")).grid(row=r, column=0, padx=16, pady=(16, 2)); r += 1
        ctk.CTkLabel(sb, text="Windows Portable" if FLAVOR == "portable" else "Windows Desktop",
                     font=ctk.CTkFont(size=12), text_color="gray").grid(row=r, column=0, padx=16, pady=(0, 14)); r += 1

        self.scan_btn = ctk.CTkButton(sb, text="Start Spectrum Scan", command=self.toggle_scan, height=38)
        self.scan_btn.grid(row=r, column=0, padx=16, pady=6, sticky="ew"); r += 1
        ctk.CTkButton(sb, text="Export CSV Log", command=self.export_csv, fg_color="#2B5B84").grid(row=r, column=0, padx=16, pady=6, sticky="ew"); r += 1
        ctk.CTkButton(sb, text="Clear Device Table", command=self.clear_devices, fg_color="gray30").grid(row=r, column=0, padx=16, pady=6, sticky="ew"); r += 1

        ctk.CTkLabel(sb, text="Filter name / MAC / maker:", anchor="w").grid(row=r, column=0, padx=16, pady=(12, 2), sticky="ew"); r += 1
        self.filter_entry = ctk.CTkEntry(sb, placeholder_text="e.g. Meshtastic, Heltec...")
        self.filter_entry.grid(row=r, column=0, padx=16, pady=(0, 6), sticky="ew"); r += 1
        self.filter_entry.bind("<KeyRelease>", lambda e: self._refresh_device_list())

        self.sort_menu = ctk.CTkOptionMenu(sb, values=[f"Sort: {s}" for s in SORT_OPTIONS],
                                           command=lambda _: self._refresh_device_list(force=True))
        self.sort_menu.grid(row=r, column=0, padx=16, pady=4, sticky="ew"); r += 1

        self.min_rssi_label = ctk.CTkLabel(sb, text="Minimum signal: -100 dBm", anchor="w", font=ctk.CTkFont(size=12))
        self.min_rssi_label.grid(row=r, column=0, padx=16, pady=(6, 0), sticky="ew"); r += 1
        self.min_rssi = ctk.CTkSlider(sb, from_=-100, to=-30, number_of_steps=70, command=self._on_min_rssi)
        self.min_rssi.set(-100)
        self.min_rssi.grid(row=r, column=0, padx=16, pady=(0, 6), sticky="ew"); r += 1

        self.chk_vars = {}
        for key, text in (("fav", "Favorites only"), ("trk", "Trackers only"), ("bcn", "Beacons only"),
                          ("named", "Has a name"), ("hide_trusted", "Hide trusted")):
            var = ctk.BooleanVar(value=False)
            self.chk_vars[key] = var
            ctk.CTkCheckBox(sb, text=text, variable=var, command=lambda: self._refresh_device_list(force=True),
                            checkbox_width=18, checkbox_height=18).grid(row=r, column=0, padx=16, pady=2, sticky="w"); r += 1

        ctk.CTkLabel(sb, text="Alerts:", anchor="w").grid(row=r, column=0, padx=16, pady=(12, 2), sticky="ew"); r += 1
        self.alert_fav = ctk.BooleanVar(value=self.config_data.get("alert_favorites", True))
        self.alert_new = ctk.BooleanVar(value=self.config_data.get("alert_new", False))
        ctk.CTkSwitch(sb, text="Favorite comes in range", variable=self.alert_fav, command=self._save_alerts).grid(row=r, column=0, padx=16, pady=2, sticky="w"); r += 1
        ctk.CTkSwitch(sb, text="Any new device", variable=self.alert_new, command=self._save_alerts).grid(row=r, column=0, padx=16, pady=2, sticky="w"); r += 1

        ctk.CTkLabel(sb, text="Display Theme:", anchor="w").grid(row=r, column=0, padx=16, pady=(12, 2), sticky="ew"); r += 1
        self.theme_menu = ctk.CTkOptionMenu(sb, values=["Dark", "OLED Black", "Light"], command=self.change_theme)
        self.theme_menu.set("OLED Black" if self.config_data.get("oled") else self.config_data.get("theme", "Dark"))
        self.theme_menu.grid(row=r, column=0, padx=16, pady=(0, 10), sticky="ew"); r += 1

        data_label = os.path.basename(DATA_DIR) + "/" if FLAVOR != "installed" else DATA_DIR
        ctk.CTkLabel(sb, text=f"Data folder:\n{data_label}", font=ctk.CTkFont(size=11), text_color="gray",
                     justify="left", wraplength=190).grid(row=r, column=0, padx=16, pady=(8, 2), sticky="w"); r += 1
        about = ctk.CTkLabel(sb, text=f"v{APP_VERSION} • GPL-3.0 • About", font=ctk.CTkFont(size=11, underline=True),
                             text_color="gray", cursor="hand2")
        about.grid(row=r, column=0, padx=16, pady=(0, 12), sticky="w"); r += 1
        about.bind("<Button-1>", lambda e: self.show_about())

        self.main_area = ctk.CTkFrame(self, fg_color="transparent")
        self.main_area.grid(row=0, column=1, sticky="nsew", padx=16, pady=16)
        self.main_area.grid_columnconfigure(0, weight=3)
        self.main_area.grid_columnconfigure(1, weight=2)
        self.main_area.grid_rowconfigure(1, weight=1)

        self.banner = ctk.CTkFrame(self.main_area)
        self.banner.grid(row=0, column=0, columnspan=2, sticky="ew", pady=(0, 12))
        self.banner.grid_columnconfigure((0, 1, 2, 3), weight=1)
        self.lbl_status = ctk.CTkLabel(self.banner, text="Spectrum: IDLE", font=ctk.CTkFont(size=16, weight="bold"))
        self.lbl_status.grid(row=0, column=0, padx=12, pady=(10, 2))
        self.lbl_count = ctk.CTkLabel(self.banner, text="Active Nodes: 0", font=ctk.CTkFont(size=15))
        self.lbl_count.grid(row=0, column=1, padx=12, pady=(10, 2))
        self.lbl_rssi = ctk.CTkLabel(self.banner, text="Mean RSSI: -- dBm", font=ctk.CTkFont(size=15))
        self.lbl_rssi.grid(row=0, column=2, padx=12, pady=(10, 2))
        self.lbl_var = ctk.CTkLabel(self.banner, text="Variance: --", font=ctk.CTkFont(size=15))
        self.lbl_var.grid(row=0, column=3, padx=12, pady=(10, 2))
        self.lbl_guidance = ctk.CTkLabel(self.banner, text="Click 'Start Spectrum Scan' to monitor local 2.4 GHz BLE traffic.",
                                         font=ctk.CTkFont(size=12), text_color="gray")
        self.lbl_guidance.grid(row=1, column=0, columnspan=4, padx=12, pady=(0, 2))
        self.lbl_alert = ctk.CTkLabel(self.banner, text="", font=ctk.CTkFont(size=12, weight="bold"), text_color="#F9A825")
        self.lbl_alert.grid(row=2, column=0, columnspan=4, padx=12, pady=(0, 8))

        self.device_list_frame = ctk.CTkScrollableFrame(self.main_area, label_text="Detected BLE Peripherals & Nodes")
        self.device_list_frame.grid(row=1, column=0, sticky="nsew", padx=(0, 8))

        self.inspector_tabs = ctk.CTkTabview(self.main_area)
        self.inspector_tabs.grid(row=1, column=1, sticky="nsew", padx=(8, 0))
        self.tab_packet = self.inspector_tabs.add("Packet Decoder")
        self.tab_finder = self.inspector_tabs.add("Finder")
        self.tab_gatt = self.inspector_tabs.add("GATT Inspector")

        self._build_packet_tab()
        self._build_finder_tab()
        self._build_gatt_tab()

        if self.config_data.get("oled"):
            self._apply_oled_colors(True)

    def _build_packet_tab(self):
        bar = ctk.CTkFrame(self.tab_packet, fg_color="transparent")
        bar.pack(fill="x", padx=8, pady=(8, 0))
        self.btn_fav = ctk.CTkButton(bar, text="☆ Favorite", width=100, command=self.toggle_favorite, state="disabled")
        self.btn_fav.pack(side="left", padx=(0, 4))
        self.btn_rename = ctk.CTkButton(bar, text="Rename…", width=90, command=self.rename_selected, state="disabled", fg_color="gray35")
        self.btn_rename.pack(side="left", padx=4)
        self.btn_whitelist = ctk.CTkButton(bar, text="Whitelist Device", command=self.toggle_selected_whitelist,
                                           state="disabled", fg_color="gray35")
        self.btn_whitelist.pack(side="right")
        self.packet_textbox = ctk.CTkTextbox(self.tab_packet, font=ctk.CTkFont(family="Consolas", size=12))
        self.packet_textbox.pack(fill="both", expand=True, padx=8, pady=8)
        self.packet_textbox.insert("1.0", "Select a device from the list to inspect raw advertisement payloads, Tx power, "
                                          "Manufacturer IDs, beacons and Service UUIDs.")

    def _build_finder_tab(self):
        f = self.tab_finder
        self.finder_name = ctk.CTkLabel(f, text="Select a device to find", font=ctk.CTkFont(size=14, weight="bold"))
        self.finder_name.pack(pady=(10, 0))
        self.finder_rssi = ctk.CTkLabel(f, text="-- dBm", font=ctk.CTkFont(size=44, weight="bold"))
        self.finder_rssi.pack()
        self.finder_dist = ctk.CTkLabel(f, text="", font=ctk.CTkFont(size=14))
        self.finder_dist.pack()
        self.finder_trend = ctk.CTkLabel(f, text="", font=ctk.CTkFont(size=22, weight="bold"))
        self.finder_trend.pack(pady=(6, 6))
        self.finder_canvas = ctk.CTkCanvas(f, width=260, height=150, highlightthickness=0, bg="#1d1e1e")
        self.finder_canvas.pack(fill="x", padx=10)
        self.beep_switch = ctk.CTkSwitch(f, text="Beep finder (higher pitch = closer)", command=self._toggle_beep)
        self.beep_switch.pack(pady=10)
        ctk.CTkLabel(f, text="Carry a laptop toward the device and watch Warmer/Colder.\n"
                             "PCs have no compass, so the direction pointer is on the Android app.",
                     font=ctk.CTkFont(size=11), text_color="gray", justify="center").pack(pady=(0, 8))

    def _build_gatt_tab(self):
        t = self.tab_gatt
        row1 = ctk.CTkFrame(t, fg_color="transparent")
        row1.pack(fill="x", padx=8, pady=(8, 2))
        self.btn_connect_gatt = ctk.CTkButton(row1, text="Connect & Discover GATT", command=self.connect_selected_gatt, state="disabled")
        self.btn_connect_gatt.pack(side="left", fill="x", expand=True, padx=(0, 4))
        self.btn_disconnect = ctk.CTkButton(row1, text="Disconnect", width=90, command=self.disconnect_gatt,
                                            state="disabled", fg_color="gray35")
        self.btn_disconnect.pack(side="right")

        self.gatt_textbox = ctk.CTkTextbox(t, font=ctk.CTkFont(family="Consolas", size=12), height=220)
        self.gatt_textbox.pack(fill="both", expand=True, padx=8, pady=4)
        self.gatt_textbox.insert("1.0", "Select a peripheral and click 'Connect & Discover GATT'. The link stays open so you "
                                        "can read, write, subscribe to notifications, or use the serial terminal.")

        row2 = ctk.CTkFrame(t, fg_color="transparent")
        row2.pack(fill="x", padx=8, pady=2)
        self.char_menu = ctk.CTkOptionMenu(row2, values=["(not connected)"], dynamic_resizing=False, width=230)
        self.char_menu.pack(side="left", fill="x", expand=True, padx=(0, 4))
        self.btn_read = ctk.CTkButton(row2, text="Read", width=60, command=self.read_selected_char, state="disabled")
        self.btn_read.pack(side="left", padx=2)
        self.btn_notify = ctk.CTkButton(row2, text="Notify", width=70, command=self.toggle_notify_selected, state="disabled")
        self.btn_notify.pack(side="left", padx=2)

        row3 = ctk.CTkFrame(t, fg_color="transparent")
        row3.pack(fill="x", padx=8, pady=2)
        self.write_entry = ctk.CTkEntry(row3, placeholder_text="Value to write (hex like 01 A0, or text)")
        self.write_entry.pack(side="left", fill="x", expand=True, padx=(0, 4))
        self.write_mode = ctk.CTkSegmentedButton(row3, values=["Hex", "Text"], width=90)
        self.write_mode.set("Hex")
        self.write_mode.pack(side="left", padx=2)
        self.btn_write = ctk.CTkButton(row3, text="Write", width=60, command=self.write_selected_char, state="disabled")
        self.btn_write.pack(side="left", padx=2)

        self.uart_row = ctk.CTkFrame(t, fg_color="transparent")
        self.uart_label = ctk.CTkLabel(self.uart_row, text="Serial:", width=50)
        self.uart_label.pack(side="left")
        self.uart_entry = ctk.CTkEntry(self.uart_row, placeholder_text="Type a command and press Enter")
        self.uart_entry.pack(side="left", fill="x", expand=True, padx=4)
        self.uart_entry.bind("<Return>", lambda e: self.send_uart())
        ctk.CTkButton(self.uart_row, text="Send", width=60, command=self.send_uart).pack(side="left")

        self.log_textbox = ctk.CTkTextbox(t, font=ctk.CTkFont(family="Consolas", size=11), height=110)
        self.log_textbox.pack(fill="x", padx=8, pady=(4, 8))

    # ---------------------------------------------------------------- theme / settings
    def change_theme(self, choice: str):
        if choice == "OLED Black":
            ctk.set_appearance_mode("Dark")
            self.config_data["theme"] = "Dark"
            self.config_data["oled"] = True
            self._apply_oled_colors(True)
        else:
            ctk.set_appearance_mode(choice)
            self.config_data["theme"] = choice
            self.config_data["oled"] = False
            self._apply_oled_colors(False)
        self._save_config()

    def _apply_oled_colors(self, enabled: bool):
        if enabled:
            self.configure(fg_color="#000000")
            self.sidebar.configure(fg_color="#080808")
            self.banner.configure(fg_color="#0D0D0D")
            self.device_list_frame.configure(fg_color="#050505")
            self.inspector_tabs.configure(fg_color="#050505")
        else:
            self.configure(fg_color=("gray92", "gray14"))
            self.sidebar.configure(fg_color=("gray86", "gray17"))
            self.banner.configure(fg_color=("gray85", "gray20"))
            self.device_list_frame.configure(fg_color=("gray90", "gray17"))
            self.inspector_tabs.configure(fg_color=("gray86", "gray17"))

    def _save_alerts(self):
        self.config_data["alert_favorites"] = bool(self.alert_fav.get())
        self.config_data["alert_new"] = bool(self.alert_new.get())
        self._save_config()

    def _on_min_rssi(self, value):
        self.min_rssi_label.configure(text=f"Minimum signal: {int(value)} dBm")
        self._refresh_device_list(force=True)

    # ---------------------------------------------------------------- thread-safe UI plumbing
    def _post(self, fn, *args):
        """Queue a UI update from a worker thread; Tk must only be touched on the main thread."""
        self._ui_queue.put((fn, args))

    def _poll_queue(self):
        try:
            while True:
                fn, args = self._ui_queue.get_nowait()
                try:
                    fn(*args)
                except Exception:
                    pass
        except queue.Empty:
            pass
        self.after(100, self._poll_queue)

    def _tick(self):
        if self.is_scanning:
            now = time.time()
            with self._lock:
                for addr in [a for a, d in self.devices.items() if now - d.last_seen_ts > FORGET_AFTER_S]:
                    del self.devices[addr]
                    self.history.pop(addr, None)
                    self.adv_times.pop(addr, None)
            self._update_dashboard()
        self._update_finder()
        self.after(1000, self._tick)

    def _flash(self, text: str):
        self.lbl_alert.configure(text=text)
        self.after(8000, lambda: self.lbl_alert.configure(text="") if self.lbl_alert.cget("text") == text else None)

    # ---------------------------------------------------------------- scanning
    def toggle_scan(self):
        if not self.is_scanning:
            if self.scan_thread is not None and self.scan_thread.is_alive():
                return  # previous scan is still shutting down
            self.is_scanning = True
            self.scan_btn.configure(text="Stop Spectrum Scan", fg_color="#A83232", hover_color="#8A2828")
            self.lbl_guidance.configure(text="Listening for Bluetooth LE advertisements…")
            self.scan_thread = threading.Thread(target=self._run_ble_loop, daemon=True)
            self.scan_thread.start()
        else:
            self.is_scanning = False
            self._reset_scan_button()
            self.lbl_status.configure(text="Spectrum: IDLE", text_color=LEVEL_COLORS["IDLE"])

    def _reset_scan_button(self):
        self.scan_btn.configure(text="Start Spectrum Scan", fg_color=["#3B8ED0", "#1F6AA5"], hover_color=["#36719F", "#144870"])

    def _run_ble_loop(self):
        loop = asyncio.new_event_loop()
        try:
            asyncio.set_event_loop(loop)
            loop.run_until_complete(self._scan_task())
        finally:
            loop.close()

    def ingest(self, device: BLEDevice, adv: AdvertisementData):
        """Record one advertisement (also used by the self-test)."""
        mfr_id = None
        mfr_hex = ""
        mfr_data = dict(adv.manufacturer_data or {})
        svc_data = dict(adv.service_data or {})
        if mfr_data:
            mfr_id = next(iter(mfr_data.keys()))
            mfr_hex = mfr_data[mfr_id].hex().upper()

        rssi = adv.rssi if adv.rssi is not None else -100
        addr = device.address
        real_name = adv.local_name or device.name
        name = real_name or "Unknown BLE Node"
        uuids = list(adv.service_uuids or []) + list(svc_data.keys())
        now = time.time()

        with self._lock:
            prev = self.devices.get(addr)
            hist = self.history.setdefault(addr, deque(maxlen=600))
            hist.append((now, rssi))
            while hist and now - hist[0][0] > HISTORY_S:
                hist.popleft()
            times = self.adv_times.setdefault(addr, deque(maxlen=24))
            times.append(now)
            beacon = ble.parse_beacon(mfr_data, svc_data) or (prev.beacon if prev else None)
            self.devices[addr] = SignalPoint(
                address=addr,
                name=name if real_name or prev is None else prev.name,
                rssi=rssi,
                estimated_distance_m=calculate_distance(rssi),
                tx_power=adv.tx_power,
                manufacturer_id=mfr_id,
                manufacturer_hex=mfr_hex,
                service_uuids=sorted(set(uuids)),
                tracker=detect_tracker(name, mfr_data, uuids),
                last_seen=datetime.now().strftime("%H:%M:%S"),
                last_seen_ts=now,
                first_seen_ts=prev.first_seen_ts if prev else now,
                seen_count=(prev.seen_count + 1) if prev else 1,
                is_whitelisted=(addr in self.whitelist),
                company=ble.company_name(mfr_id),
                beacon=beacon,
                interval_ms=ble.estimate_interval_ms(list(times)),
                has_name=bool(real_name) or (prev.has_name if prev else False),
                ble_device=device,
            )

        fav = self.favorites.get(addr)
        if fav is not None:
            absent = now - (prev.last_seen_ts if prev else fav.get("last_seen", 0))
            fav["last_seen"] = now
            if absent > FAVORITE_ABSENT_S and self.alert_fav.get():
                label = fav.get("nickname") or name
                self._post(lambda: (beep(), self._flash(f"★ {label} is in range")))
        if addr not in self.session_seen:
            self.session_seen.add(addr)
            if self.alert_new.get() and prev is None and now - self._last_new_alert > 5:
                self._last_new_alert = now
                self._post(lambda: (beep("new"), self._flash(f"New device: {name} ({addr})")))

    async def _scan_task(self):
        def detection_callback(device: BLEDevice, adv: AdvertisementData):
            if self.is_scanning:
                self.ingest(device, adv)

        try:
            async with BleakScanner(detection_callback=detection_callback):
                while self.is_scanning:
                    await asyncio.sleep(0.5)
        except Exception as e:
            msg = str(e) or e.__class__.__name__
            self.is_scanning = False
            self._post(self._scan_failed, msg)

    def _scan_failed(self, msg: str):
        self._reset_scan_button()
        self.lbl_status.configure(text="Spectrum: IDLE", text_color=LEVEL_COLORS["IDLE"])
        messagebox.showerror(
            "Bluetooth Adapter Error",
            "Couldn't access the Windows Bluetooth LE radio.\n\n"
            "Make sure Bluetooth is turned on in Windows Settings and this PC has a "
            f"Bluetooth 4.0+ adapter.\n\nDetails: {msg}"
        )

    # ---------------------------------------------------------------- dashboard
    def _snapshot(self) -> List[SignalPoint]:
        with self._lock:
            return list(self.devices.values())

    def _update_dashboard(self):
        report = analyze_spectrum(self._snapshot())
        self.lbl_status.configure(text=f"Spectrum: {report['level']}", text_color=LEVEL_COLORS.get(report["level"]))
        self.lbl_count.configure(text=f"Active Nodes: {report['count']}")
        self.lbl_rssi.configure(text=f"Mean RSSI: {report['avg_rssi']} dBm")
        self.lbl_var.configure(text=f"Variance: {report['variance']}")
        self.lbl_guidance.configure(text=report["action"])
        self._refresh_device_list()
        if self.selected_address:
            self._render_packet(self.selected_address)

    def _visible_devices(self) -> List[SignalPoint]:
        query = self.filter_entry.get().strip().lower()
        min_rssi = self.min_rssi.get()
        c = {k: v.get() for k, v in self.chk_vars.items()}
        out = []
        for d in self._snapshot():
            name = self.display_name(d)
            if query and query not in name.lower() and query not in d.address.lower() and query not in (d.company or "").lower():
                continue
            if d.rssi < min_rssi:
                continue
            if c["fav"] and d.address not in self.favorites:
                continue
            if c["trk"] and not d.tracker:
                continue
            if c["bcn"] and not d.beacon:
                continue
            if c["named"] and not (d.has_name or d.address in self.favorites):
                continue
            if c["hide_trusted"] and d.is_whitelisted:
                continue
            out.append(d)
        sort = self.sort_menu.get().replace("Sort: ", "")
        if sort == "Name":
            out.sort(key=lambda d: self.display_name(d).lower())
        elif sort == "Last seen":
            out.sort(key=lambda d: d.last_seen_ts, reverse=True)
        elif sort == "First seen":
            out.sort(key=lambda d: d.first_seen_ts)
        else:
            out.sort(key=lambda d: d.rssi, reverse=True)
        out.sort(key=lambda d: d.address not in self.favorites)  # favorites first (stable sort)
        return out

    def _refresh_device_list(self, force: bool = False):
        visible = self._visible_devices()
        visible_addrs = [d.address for d in visible]

        for addr in list(self._device_buttons):
            if addr not in visible_addrs:
                self._device_buttons.pop(addr).destroy()

        for dev in visible:
            tags = ""
            if dev.tracker:
                tags += f"  [TRACKER: {dev.tracker}]"
            if dev.beacon:
                tags += f"  [{dev.beacon[0]}]"
            if dev.is_whitelisted:
                tags += "  [TRUSTED]"
            star = "★ " if dev.address in self.favorites else ""
            maker = f" • {dev.company}" if dev.company else ""
            text = (f"{star}{self.display_name(dev)}{tags} | {dev.rssi} dBm (~{dev.estimated_distance_m}m)\n"
                    f"MAC: {dev.address}{maker} • Seen: {dev.last_seen}")
            color = "#1A2634" if dev.address == self.selected_address else ("gray82", "gray22")
            btn = self._device_buttons.get(dev.address)
            if btn is None:
                btn = ctk.CTkButton(
                    self.device_list_frame, anchor="w", height=52,
                    text_color=("gray10", "gray95"),
                    command=lambda a=dev.address: self.select_device(a)
                )
                self._device_buttons[dev.address] = btn
            btn.configure(text=text, fg_color=color)
            label = getattr(btn, "_text_label", None)  # left-align both lines of the entry
            if label is not None:
                label.configure(justify="left")
            btn.configure(text_color="white" if dev.address == self.selected_address else ("gray10", "gray95"))

        if force or visible_addrs != self._last_order:
            for addr in visible_addrs:
                self._device_buttons[addr].pack_forget()
            for addr in visible_addrs:
                self._device_buttons[addr].pack(fill="x", padx=4, pady=3)
            self._last_order = visible_addrs

    def select_device(self, address: str):
        self.selected_address = address
        with self._lock:
            dev = self.devices.get(address)
        if not dev:
            return
        if self.client is None:
            self.btn_connect_gatt.configure(state="normal")
        for b in (self.btn_whitelist, self.btn_fav, self.btn_rename):
            b.configure(state="normal")
        self.btn_whitelist.configure(text="Remove Whitelist" if dev.is_whitelisted else "Whitelist Device")
        self.btn_fav.configure(text="★ Favorite" if address in self.favorites else "☆ Favorite")
        self._render_packet(address)
        self._update_finder()
        self._refresh_device_list()

    def _render_packet(self, address: str):
        with self._lock:
            dev = self.devices.get(address)
        if not dev:
            return
        nick = (self.favorites.get(address) or {}).get("nickname")
        company = f" ({dev.company})" if dev.company else ""
        details = (
            f"=== RAW ADVERTISING PACKET REPORT ===\n"
            f"Device Name    : {dev.name}\n"
            + (f"Your Name      : {nick}\n" if nick else "") +
            f"MAC Address    : {dev.address}\n"
            f"Current RSSI   : {dev.rssi} dBm\n"
            f"Est. Distance  : ~{dev.estimated_distance_m} meters\n"
            f"Tx Power Level : {dev.tx_power if dev.tx_power is not None else 'Not Advertised'}\n"
            f"Adv. Interval  : {f'≈ {dev.interval_ms} ms' if dev.interval_ms else 'measuring…'}\n"
            f"Trusted Status : {'Whitelisted' if dev.is_whitelisted else 'Unverified'}\n"
            f"Tracker Check  : {dev.tracker or 'Not a known tracker'}\n"
            f"Times Seen     : {dev.seen_count}\n"
            f"First Seen     : {datetime.fromtimestamp(dev.first_seen_ts).strftime('%H:%M:%S')}\n"
            f"Last Seen      : {dev.last_seen}\n\n"
            f"--- Manufacturer Specific Data ---\n"
            f"Company ID (Hex) : {f'0x{dev.manufacturer_id:04X}' if dev.manufacturer_id is not None else 'None'}{company}\n"
            f"Payload (Hex)    : {dev.manufacturer_hex or 'None'}\n\n"
        )
        if dev.beacon:
            details += f"--- Beacon: {dev.beacon[0]} ---\n"
            for k, v in dev.beacon[1]:
                details += f"  {k:<16}: {v}\n"
            details += "\n"
        details += "--- Advertised Service UUIDs ---\n"
        if dev.service_uuids:
            for u in dev.service_uuids:
                details += f"  • {ble.label(ble.service_name(u), u)}\n"
        else:
            details += "  (No service UUIDs in primary advertisement)\n"

        current = self.packet_textbox.get("1.0", "end-1c")
        if current != details:
            self.packet_textbox.delete("1.0", "end")
            self.packet_textbox.insert("1.0", details)

    # ---------------------------------------------------------------- favorites / whitelist
    def toggle_favorite(self):
        a = self.selected_address
        if not a:
            return
        if a in self.favorites:
            del self.favorites[a]
        else:
            self.favorites[a] = {"nickname": None, "last_seen": time.time()}
        self._save_config()
        self.select_device(a)
        self._refresh_device_list(force=True)

    def rename_selected(self):
        a = self.selected_address
        if not a:
            return
        dialog = ctk.CTkInputDialog(text="Name this device (e.g. \"Car keys\"). Leave blank to clear.\n"
                                         "Naming a device also adds it to favorites.", title="Rename device")
        value = dialog.get_input()
        if value is None:
            return
        value = value.strip()
        if value:
            self.favorites.setdefault(a, {"last_seen": time.time()})["nickname"] = value
        elif a in self.favorites:
            self.favorites[a]["nickname"] = None
        self._save_config()
        self.select_device(a)
        self._refresh_device_list(force=True)

    def toggle_selected_whitelist(self):
        if not self.selected_address:
            return
        if self.selected_address in self.whitelist:
            self.whitelist.remove(self.selected_address)
        else:
            self.whitelist.add(self.selected_address)

        with self._lock:
            if self.selected_address in self.devices:
                self.devices[self.selected_address].is_whitelisted = (self.selected_address in self.whitelist)
        self._save_config()
        self.select_device(self.selected_address)
        self._update_dashboard()

    # ---------------------------------------------------------------- finder
    def _update_finder(self):
        a = self.selected_address
        with self._lock:
            dev = self.devices.get(a) if a else None
            hist = list(self.history.get(a, [])) if a else []
        if not dev:
            return
        self.finder_name.configure(text=f"Finding {self.display_name(dev)}")
        self.finder_rssi.configure(text=f"{dev.rssi} dBm")
        self.finder_dist.configure(text=f"≈ {dev.estimated_distance_m} m away (rough)")
        trend = ble.signal_trend(hist, time.time())
        self.finder_trend.configure(
            text={"WARMER": "▲ Warmer — getting closer", "COLDER": "▼ Colder — moving away"}.get(trend, "• Steady"),
            text_color={"WARMER": "#EF6C00", "COLDER": "#42A5F5"}.get(trend, "gray60"))
        c = self.finder_canvas
        c.delete("all")
        w = max(c.winfo_width(), 300)
        h = int(c.cget("height"))
        for level in (-90, -70, -50):
            y = h * (1 - (level + 100) / 70)
            c.create_line(0, y, w, y, fill="#333333")
            c.create_text(4, y - 7, text=f"{level}", fill="#777777", anchor="w", font=("Segoe UI", 8))
        now = time.time()
        pts = [(w * (1 - (now - t) / 60), h * (1 - (min(max(r + 100, 0), 70)) / 70)) for t, r in hist if now - t <= 60]
        if len(pts) >= 2:
            c.create_line(*[v for p in pts for v in p], fill="#42A5F5", width=2)

    def _toggle_beep(self):
        self._beep_finder = bool(self.beep_switch.get())

    def _beep_tick(self):
        if self._beep_finder and winsound is not None and self.selected_address:
            with self._lock:
                dev = self.devices.get(self.selected_address)
            if dev:
                freq = int(300 + ((min(max(dev.rssi + 100, 0), 70)) / 70) * 1500)
                threading.Thread(target=lambda: winsound.Beep(freq, 120), daemon=True).start()
        self.after(700, self._beep_tick)

    # ---------------------------------------------------------------- GATT (persistent session)
    def _log(self, text: str):
        self.log_textbox.insert("end", f"{datetime.now().strftime('%H:%M:%S')}  {text}\n")
        self.log_textbox.see("end")

    def _run_gatt(self, coro):
        return asyncio.run_coroutine_threadsafe(coro, self.gatt_loop)

    def connect_selected_gatt(self):
        if not self.selected_address:
            return
        addr = self.selected_address
        with self._lock:
            dev = self.devices.get(addr)
        target = dev.ble_device if dev and dev.ble_device else addr
        self.btn_connect_gatt.configure(state="disabled", text="Connecting…")
        self.inspector_tabs.set("GATT Inspector")
        self._set_gatt_text(f"Connecting to {addr} via Windows GATT stack...\n")
        self._run_gatt(self._gatt_connect(target, addr))

    async def _gatt_connect(self, target, address: str):
        try:
            client = BleakClient(target, timeout=15.0,
                                 disconnected_callback=lambda c: self._post(self._on_gatt_lost, address))
            await client.connect()
            self.client = client
            self.gatt_address = address
            self.gatt_values = {}
            self.notifying = set()
            chars = {}
            summary = []
            wanted = [("2A00", "Device name"), ("2A29", "Manufacturer"), ("2A24", "Model"), ("2A25", "Serial number"),
                      ("2A27", "Hardware"), ("2A26", "Firmware"), ("2A28", "Software"), ("2A01", "Appearance"),
                      ("2A19", "Battery")]
            for service in client.services:
                for ch in service.characteristics:
                    cname = ble.characteristic_name(ch.uuid) or "Characteristic"
                    chars[f"{cname} [{ble.short_id(ch.uuid)}] #{ch.handle}"] = ch
            for sid, label in wanted:
                ch = next((c for c in chars.values() if ble.short_id(c.uuid) == sid and "read" in c.properties), None)
                if ch is None:
                    continue
                try:
                    raw = bytes(await client.read_gatt_char(ch))
                    self.gatt_values[ch.uuid + f"#{ch.handle}"] = raw
                    summary.append((label, ble.decode_known(ch.uuid, raw) or raw.hex().upper()))
                except Exception:
                    pass
            uart = None
            uuids = {c.uuid.lower() for c in chars.values()}
            for prof in ble.UART_PROFILES:
                if prof[2] in uuids and prof[3] in uuids:
                    uart = prof
                    break
            self.uart = uart
            self.gatt_chars = chars
            self._post(self._on_gatt_ready, address, summary, client.mtu_size)
            if uart:
                tx = next(c for c in chars.values() if c.uuid.lower() == uart[3])
                await client.start_notify(tx, self._on_notify)
                self.notifying.add(tx.handle)
        except Exception as e:
            msg = str(e) or e.__class__.__name__
            self.client = None
            self._post(self._set_gatt_text,
                       f"GATT Connection Failed:\n{msg}\n\n"
                       "Tips: the device must be connectable and in range; some devices "
                       "need to be paired in Windows Bluetooth settings first.")
            self._post(self._gatt_buttons, False)

    def _on_gatt_ready(self, address: str, summary, mtu):
        self._gatt_buttons(True)
        self._log(f"Connected to {address} (MTU {mtu})")
        names = list(self.gatt_chars.keys()) or ["(no characteristics)"]
        self.char_menu.configure(values=names)
        self.char_menu.set(names[0])
        if self.uart:
            self.uart_label.configure(text="Serial:")
            self.uart_row.pack(fill="x", padx=8, pady=2, before=self.log_textbox)
            self._log(f"{self.uart[0]} found — type in the Serial box to talk to the device")
        if summary:
            low = [v for k, v in summary if k == "Battery" and v.endswith("%") and v[:-1].isdigit() and int(v[:-1]) <= 20]
            if low:
                self._log("⚠ Low battery")
        self._render_gatt(summary)

    def _render_gatt(self, summary=None):
        if summary is not None:
            self._gatt_summary = summary
        client = self.client
        if client is None:
            return
        lines = []
        if getattr(self, "_gatt_summary", None):
            lines.append("=== Device summary ===\n")
            for k, v in self._gatt_summary:
                lines.append(f"  {k:<14}: {v}\n")
            lines.append("\n")
        for service in client.services:
            lines.append(f"[SERVICE] {ble.label(ble.service_name(service.uuid), service.uuid)}\n")
            for ch in service.characteristics:
                props = ", ".join(ch.properties)
                key = ch.uuid + f"#{ch.handle}"
                val = self.gatt_values.get(key)
                val_str = f"\n  │    Value: {ble.format_value(ch.uuid, val)}" if val is not None else ""
                live = "  [notifying]" if ch.handle in self.notifying else ""
                lines.append(f"  ├─ [CHAR] {ble.label(ble.characteristic_name(ch.uuid), ch.uuid)}{live}\n"
                             f"  │    Props: [{props}]{val_str}\n")
                for d in ch.descriptors:
                    lines.append(f"  │    └ {ble.descriptor_name(d.uuid) or d.uuid}\n")
            lines.append("\n")
        self._set_gatt_text("".join(lines))

    def _gatt_buttons(self, connected: bool):
        state = "normal" if connected else "disabled"
        for b in (self.btn_read, self.btn_notify, self.btn_write, self.btn_disconnect):
            b.configure(state=state)
        self.btn_connect_gatt.configure(state="disabled" if connected else ("normal" if self.selected_address else "disabled"),
                                        text="Connected" if connected else "Connect & Discover GATT")
        if not connected:
            self.uart_row.pack_forget()

    def _on_gatt_lost(self, address: str):
        if self.client is not None:
            self._log(f"Link to {address} closed")
        self.client = None
        self._gatt_buttons(False)

    def disconnect_gatt(self):
        client = self.client
        self.client = None
        if client is not None:
            self._run_gatt(client.disconnect())
        self._gatt_buttons(False)
        self._log("Disconnected")

    def _selected_char(self):
        return self.gatt_chars.get(self.char_menu.get())

    def read_selected_char(self):
        ch = self._selected_char()
        if ch is None or self.client is None:
            return
        self._run_gatt(self._gatt_read(ch))

    async def _gatt_read(self, ch):
        try:
            raw = bytes(await self.client.read_gatt_char(ch))
            self.gatt_values[ch.uuid + f"#{ch.handle}"] = raw
            self._post(self._log, f"Read {ble.short_id(ch.uuid)}: {ble.format_value(ch.uuid, raw)}")
            self._post(self._render_gatt)
        except Exception as e:
            self._post(self._log, f"Read failed: {e}")

    def write_selected_char(self):
        ch = self._selected_char()
        if ch is None or self.client is None:
            return
        text = self.write_entry.get()
        if self.write_mode.get() == "Hex":
            clean = "".join(c for c in text if c not in " :-").removeprefix("0x")
            try:
                data = bytes.fromhex(clean)
            except ValueError:
                messagebox.showerror("Write", "That isn't valid hex. Example: 01 A0 FF")
                return
        else:
            data = text.encode("utf-8")
        if not data:
            return
        self._run_gatt(self._gatt_write(ch, data))

    async def _gatt_write(self, ch, data: bytes):
        try:
            response = "write" in ch.properties
            await self.client.write_gatt_char(ch, data, response=response)
            self._post(self._log, f"Wrote {ble.short_id(ch.uuid)}: {data.hex().upper()}")
        except Exception as e:
            self._post(self._log, f"Write failed: {e}")

    def toggle_notify_selected(self):
        ch = self._selected_char()
        if ch is None or self.client is None:
            return
        if "notify" not in ch.properties and "indicate" not in ch.properties:
            self._log("That characteristic doesn't support notifications.")
            return
        self._run_gatt(self._gatt_notify(ch, ch.handle not in self.notifying))

    async def _gatt_notify(self, ch, enable: bool):
        try:
            if enable:
                await self.client.start_notify(ch, self._on_notify)
                self.notifying.add(ch.handle)
            else:
                await self.client.stop_notify(ch)
                self.notifying.discard(ch.handle)
            self._post(self._log, f"{'Subscribed to' if enable else 'Unsubscribed from'} {ble.short_id(ch.uuid)}")
            self._post(self._render_gatt)
        except Exception as e:
            self._post(self._log, f"Notify failed: {e}")

    def _on_notify(self, ch, data: bytearray):
        raw = bytes(data)
        self.gatt_values[ch.uuid + f"#{ch.handle}"] = raw
        if self.uart and ch.uuid.lower() == self.uart[3]:
            self._post(self._log, "« " + raw.decode("utf-8", errors="replace").rstrip("\r\n"))
        else:
            self._post(self._log, f"Notify {ble.short_id(ch.uuid)}: {ble.format_value(ch.uuid, raw)}")

    def send_uart(self):
        if not self.uart or self.client is None:
            return
        text = self.uart_entry.get()
        self.uart_entry.delete(0, "end")
        rx = next((c for c in self.gatt_chars.values() if c.uuid.lower() == self.uart[2]), None)
        if rx is None:
            return
        self._log("» " + text)
        self._run_gatt(self._gatt_uart_send(rx, (text + "\n").encode("utf-8")))

    async def _gatt_uart_send(self, rx, data: bytes):
        try:
            chunk = max(20, (self.client.mtu_size or 23) - 3)
            for i in range(0, len(data), chunk):
                await self.client.write_gatt_char(rx, data[i:i + chunk], response="write" in rx.properties)
        except Exception as e:
            self._post(self._log, f"Send failed: {e}")

    def _set_gatt_text(self, text: str):
        self.gatt_textbox.delete("1.0", "end")
        self.gatt_textbox.insert("1.0", text)

    # ---------------------------------------------------------------- export / misc
    def export_csv(self):
        devices = self._snapshot()
        if not devices:
            messagebox.showinfo("Export CSV", "No scan data available to export.")
            return
        default_name = f"bluepulse_windows_{datetime.now().strftime('%Y%m%d_%H%M%S')}.csv"
        path = filedialog.asksaveasfilename(
            initialdir=default_export_dir(),
            initialfile=default_name,
            defaultextension=".csv",
            filetypes=[("CSV Files", "*.csv")]
        )
        if not path:
            return
        try:
            with open(path, "w", newline="", encoding="utf-8") as f:
                writer = csv.writer(f)
                writer.writerow(["MAC_Address", "Name", "Custom_Name", "Maker", "RSSI_dBm", "Est_Distance_m", "Tx_Power",
                                 "Adv_Interval_ms", "Manufacturer_ID", "Payload_Hex", "Service_UUIDs", "Beacon",
                                 "Tracker", "Favorite", "Whitelisted", "Times_Seen", "First_Seen", "Last_Seen"])
                for d in devices:
                    fav = self.favorites.get(d.address)
                    writer.writerow([
                        d.address, d.name, (fav or {}).get("nickname") or "", d.company or "", d.rssi,
                        d.estimated_distance_m, d.tx_power if d.tx_power is not None else "",
                        d.interval_ms or "",
                        f"0x{d.manufacturer_id:04X}" if d.manufacturer_id is not None else "",
                        d.manufacturer_hex, " ".join(d.service_uuids),
                        (d.beacon[0] + " " + "; ".join(f"{k}={v}" for k, v in d.beacon[1])) if d.beacon else "",
                        d.tracker, fav is not None, d.is_whitelisted, d.seen_count,
                        datetime.fromtimestamp(d.first_seen_ts).strftime("%H:%M:%S"), d.last_seen
                    ])
        except OSError as e:
            messagebox.showerror("Export Failed", f"Couldn't save the file:\n{e}")
            return
        messagebox.showinfo("Export Complete", f"Saved scan log to:\n{path}")

    def clear_devices(self):
        with self._lock:
            self.devices.clear()
            self.history.clear()
            self.adv_times.clear()
        self.selected_address = None
        for b in (self.btn_whitelist, self.btn_fav, self.btn_rename):
            b.configure(state="disabled")
        if self.client is None:
            self.btn_connect_gatt.configure(state="disabled")
        self._update_dashboard()

    def show_about(self):
        messagebox.showinfo(
            f"About {APP_NAME}",
            f"{APP_NAME} Desktop {APP_VERSION}"
            f"{' (Portable)' if FLAVOR == 'portable' else ''}\n"
            "2.4 GHz Spectrum & BLE Diagnostic Tool\n\n"
            "Copyright (C) 2026 Christopher Ferguson\n\n"
            "This program is free software: you can redistribute it and/or modify it under "
            "the terms of the GNU General Public License as published by the Free Software "
            "Foundation, either version 3 of the License, or (at your option) any later version.\n\n"
            "This program comes with ABSOLUTELY NO WARRANTY.\n\n"
            f"Data folder: {DATA_DIR}"
        )

    def _on_close(self):
        self.is_scanning = False
        self._beep_finder = False
        if self.client is not None:
            try:
                self._run_gatt(self.client.disconnect()).result(timeout=3)
            except Exception:
                pass
        self._save_config()
        self.destroy()


def _self_test() -> str:
    """Build the window, feed it sample advertisements, and exercise every panel."""
    app = BluePulseDesktopApp()
    from bleak.backends.device import BLEDevice as _Dev

    def adv(name, rssi, mfr=None, svc=None, uuids=None):
        return AdvertisementData(local_name=name, manufacturer_data=mfr or {}, service_data=svc or {},
                                 service_uuids=uuids or [], tx_power=None, rssi=rssi, platform_data=())

    ibeacon = bytes.fromhex("0215B1E0B0F020264C509B1E5055534500010007002AC5")
    samples = [
        (_Dev("D4:8A:FC:11:22:33", "Heltec V4 Mesh", None), adv("Heltec V4 Mesh", -48, {0x02E5: b"\x01\x02"},
                                                                 uuids=["6ba1b218-15a8-461f-9fa8-5dcae273eafd"])),
        (_Dev("6C:3A:91:0E:44:10", None, None), adv(None, -63, {0x004C: bytes.fromhex("1219100000")})),
        (_Dev("C0:FF:EE:00:00:01", None, None), adv(None, -70, {0x004C: ibeacon})),
        (_Dev("E1:5F:0A:93:2C:B8", "Tile", None), adv("Tile", -71, uuids=["0000feed-0000-1000-8000-00805f9b34fb"])),
    ]
    for _ in range(6):
        for dev, ad in samples:
            app.ingest(dev, ad)
            time.sleep(0.01)
    app.favorites["D4:8A:FC:11:22:33"] = {"nickname": "Shack node", "last_seen": time.time()}
    app.is_scanning = True
    app._update_dashboard()
    app.select_device("C0:FF:EE:00:00:01")
    text = app.packet_textbox.get("1.0", "end")
    assert "iBeacon" in text and "Apple" in text, "beacon/company decoding failed"
    app.select_device("D4:8A:FC:11:22:33")
    assert "Espressif" in app.packet_textbox.get("1.0", "end"), "company names not loaded"
    app._update_finder()
    app.update()
    result = f"SELF-TEST OK {APP_VERSION} {FLAVOR} {DATA_DIR} devices={len(app.devices)}"
    app.is_scanning = False
    app.destroy()
    return result


def main():
    if "--self-test" in sys.argv:
        # Used by the build to confirm the packaged app starts and its decoders work.
        try:
            result = _self_test()
        except Exception as e:  # report instead of crashing silently in a windowed build
            result = f"SELF-TEST FAILED {e!r}"
        print(result)
        with open(os.path.join(DATA_DIR, "selftest.log"), "w", encoding="utf-8") as f:
            f.write(result + "\n")
        return
    app = BluePulseDesktopApp()
    app.mainloop()


if __name__ == "__main__":
    main()
