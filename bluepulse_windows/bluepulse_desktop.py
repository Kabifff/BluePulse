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
from dataclasses import dataclass, field
from datetime import datetime
from typing import Dict, List, Optional

import customtkinter as ctk
from tkinter import filedialog, messagebox
from bleak import BleakClient, BleakScanner
from bleak.backends.device import BLEDevice
from bleak.backends.scanner import AdvertisementData

APP_NAME = "Blue Pulse"
APP_VERSION = "1.0.0"

try:  # Written by the build script: "installed" or "portable"
    from bluepulse_flavor import FLAVOR
except ImportError:  # Running from source
    FLAVOR = "source"

ACTIVE_WINDOW_S = 15      # devices heard in the last 15 s count toward the spectrum report
FORGET_AFTER_S = 60       # devices silent for 60 s drop off the table
MEASURED_POWER = -59      # expected RSSI at 1 m, used for distance estimates

APPLE_ID = 0x004C
SMART_TAG_UUID = "0000fd5a"
TILE_UUIDS = ("0000feed", "0000feec")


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


# --------------------------------------------------------------------------- app
class BluePulseDesktopApp(ctk.CTk):
    def __init__(self):
        super().__init__()

        title_suffix = " (Portable)" if FLAVOR == "portable" else ""
        self.title(f"Blue Pulse Desktop{title_suffix} — 2.4 GHz BLE Spectrum & GATT Analyzer")
        self.geometry("1180x760")
        self.minsize(980, 640)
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
        self.whitelist: set = set(self.config_data.get("whitelist", []))
        self.is_scanning = False
        self.scan_thread: Optional[threading.Thread] = None
        self.selected_address: Optional[str] = None
        self._device_buttons: Dict[str, ctk.CTkButton] = {}
        self._last_order: List[str] = []

        self._build_ui()
        self.protocol("WM_DELETE_WINDOW", self._on_close)
        self.after(100, self._poll_queue)
        self.after(1000, self._tick)

    # ---------------------------------------------------------------- config
    def _load_config(self) -> dict:
        if os.path.exists(CONFIG_FILE):
            try:
                with open(CONFIG_FILE, "r", encoding="utf-8") as f:
                    return json.load(f)
            except Exception:
                pass
        return {"theme": "Dark", "oled": False, "whitelist": []}

    def _save_config(self):
        self.config_data["whitelist"] = sorted(list(self.whitelist))
        try:
            with open(CONFIG_FILE, "w", encoding="utf-8") as f:
                json.dump(self.config_data, f, indent=2)
        except OSError:
            pass

    # ---------------------------------------------------------------- layout
    def _build_ui(self):
        self.grid_columnconfigure(1, weight=1)
        self.grid_rowconfigure(0, weight=1)

        self.sidebar = ctk.CTkFrame(self, width=230, corner_radius=0)
        self.sidebar.grid(row=0, column=0, sticky="nsew")
        self.sidebar.grid_rowconfigure(9, weight=1)

        ctk.CTkLabel(
            self.sidebar, text="BLUE PULSE", font=ctk.CTkFont(size=22, weight="bold")
        ).grid(row=0, column=0, padx=20, pady=(20, 4))
        ctk.CTkLabel(
            self.sidebar,
            text="Windows Portable" if FLAVOR == "portable" else "Windows Desktop",
            font=ctk.CTkFont(size=12), text_color="gray"
        ).grid(row=1, column=0, padx=20, pady=(0, 20))

        self.scan_btn = ctk.CTkButton(
            self.sidebar, text="Start Spectrum Scan", command=self.toggle_scan, height=38
        )
        self.scan_btn.grid(row=2, column=0, padx=20, pady=8, sticky="ew")

        self.export_btn = ctk.CTkButton(
            self.sidebar, text="Export CSV Log", command=self.export_csv, fg_color="#2B5B84"
        )
        self.export_btn.grid(row=3, column=0, padx=20, pady=8, sticky="ew")

        self.clear_btn = ctk.CTkButton(
            self.sidebar, text="Clear Device Table", command=self.clear_devices, fg_color="gray30"
        )
        self.clear_btn.grid(row=4, column=0, padx=20, pady=8, sticky="ew")

        ctk.CTkLabel(self.sidebar, text="Filter MAC / Name:", anchor="w").grid(
            row=5, column=0, padx=20, pady=(16, 2), sticky="ew"
        )
        self.filter_entry = ctk.CTkEntry(self.sidebar, placeholder_text="e.g. Meshtastic, Heltec...")
        self.filter_entry.grid(row=6, column=0, padx=20, pady=(0, 12), sticky="ew")
        self.filter_entry.bind("<KeyRelease>", lambda e: self._refresh_device_list())

        ctk.CTkLabel(self.sidebar, text="Display Theme:", anchor="w").grid(
            row=7, column=0, padx=20, pady=(8, 2), sticky="ew"
        )
        self.theme_menu = ctk.CTkOptionMenu(
            self.sidebar,
            values=["Dark", "OLED Black", "Light"],
            command=self.change_theme
        )
        self.theme_menu.set("OLED Black" if self.config_data.get("oled") else self.config_data.get("theme", "Dark"))
        self.theme_menu.grid(row=8, column=0, padx=20, pady=(0, 12), sticky="ew")

        data_label = os.path.basename(DATA_DIR) + "/" if FLAVOR != "installed" else DATA_DIR
        ctk.CTkLabel(
            self.sidebar,
            text=f"Data folder:\n{data_label}",
            font=ctk.CTkFont(size=11),
            text_color="gray",
            justify="left",
            wraplength=190
        ).grid(row=10, column=0, padx=20, pady=(15, 4), sticky="sw")

        about = ctk.CTkLabel(
            self.sidebar,
            text=f"v{APP_VERSION} • GPL-3.0 • About",
            font=ctk.CTkFont(size=11, underline=True),
            text_color="gray",
            cursor="hand2"
        )
        about.grid(row=11, column=0, padx=20, pady=(0, 15), sticky="sw")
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

        self.lbl_guidance = ctk.CTkLabel(
            self.banner, text="Click 'Start Spectrum Scan' to monitor local 2.4 GHz BLE traffic.",
            font=ctk.CTkFont(size=12), text_color="gray"
        )
        self.lbl_guidance.grid(row=1, column=0, columnspan=4, padx=12, pady=(0, 10))

        self.device_list_frame = ctk.CTkScrollableFrame(self.main_area, label_text="Detected BLE Peripherals & Nodes")
        self.device_list_frame.grid(row=1, column=0, sticky="nsew", padx=(0, 8))

        self.inspector_tabs = ctk.CTkTabview(self.main_area)
        self.inspector_tabs.grid(row=1, column=1, sticky="nsew", padx=(8, 0))

        self.tab_packet = self.inspector_tabs.add("Packet Decoder")
        self.tab_gatt = self.inspector_tabs.add("GATT Inspector")

        self.packet_textbox = ctk.CTkTextbox(self.tab_packet, font=ctk.CTkFont(family="Consolas", size=12))
        self.packet_textbox.pack(fill="both", expand=True, padx=8, pady=8)
        self.packet_textbox.insert("1.0", "Select a device from the list to inspect raw advertisement payloads, Tx power, Manufacturer IDs, and Service UUIDs.")

        self.gatt_controls = ctk.CTkFrame(self.tab_gatt, fg_color="transparent")
        self.gatt_controls.pack(fill="x", padx=8, pady=(8, 4))

        self.btn_connect_gatt = ctk.CTkButton(
            self.gatt_controls, text="Connect & Discover GATT", command=self.connect_selected_gatt, state="disabled"
        )
        self.btn_connect_gatt.pack(side="left", fill="x", expand=True, padx=(0, 4))

        self.btn_whitelist = ctk.CTkButton(
            self.gatt_controls, text="Whitelist Device", command=self.toggle_selected_whitelist, state="disabled", fg_color="gray35"
        )
        self.btn_whitelist.pack(side="right", padx=(4, 0))

        self.gatt_textbox = ctk.CTkTextbox(self.tab_gatt, font=ctk.CTkFont(family="Consolas", size=12))
        self.gatt_textbox.pack(fill="both", expand=True, padx=8, pady=8)
        self.gatt_textbox.insert("1.0", "Select a peripheral and click 'Connect & Discover GATT' to enumerate services and characteristics.")

        if self.config_data.get("oled"):
            self._apply_oled_colors(True)

    # ---------------------------------------------------------------- theme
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
            self._update_dashboard()
        self.after(1000, self._tick)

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

    async def _scan_task(self):
        def detection_callback(device: BLEDevice, adv: AdvertisementData):
            if not self.is_scanning:
                return
            mfr_id = None
            mfr_hex = ""
            mfr_data = dict(adv.manufacturer_data or {})
            if mfr_data:
                mfr_id = next(iter(mfr_data.keys()))
                mfr_hex = mfr_data[mfr_id].hex().upper()

            rssi = adv.rssi if adv.rssi is not None else -100
            addr = device.address
            name = adv.local_name or device.name or "Unknown BLE Node"
            uuids = list(adv.service_uuids or []) + [u for u in (adv.service_data or {}).keys()]
            now = time.time()

            with self._lock:
                prev = self.devices.get(addr)
                self.devices[addr] = SignalPoint(
                    address=addr,
                    name=name if name != "Unknown BLE Node" or prev is None else prev.name,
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
                    ble_device=device,
                )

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

    def _refresh_device_list(self):
        query = self.filter_entry.get().strip().lower()
        sorted_devs = sorted(self._snapshot(), key=lambda d: d.rssi, reverse=True)
        visible = [d for d in sorted_devs
                   if not query or query in d.name.lower() or query in d.address.lower()]
        visible_addrs = [d.address for d in visible]

        for addr in list(self._device_buttons):
            if addr not in visible_addrs:
                self._device_buttons.pop(addr).destroy()

        for dev in visible:
            tags = ""
            if dev.tracker:
                tags += f"  [TRACKER: {dev.tracker}]"
            if dev.is_whitelisted:
                tags += "  [TRUSTED]"
            text = (f"{dev.name}{tags} | {dev.rssi} dBm (~{dev.estimated_distance_m}m)\n"
                    f"MAC: {dev.address} • Seen: {dev.last_seen}")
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
            if dev.address == self.selected_address:
                btn.configure(text_color="white")
            else:
                btn.configure(text_color=("gray10", "gray95"))

        if visible_addrs != self._last_order:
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

        self.btn_connect_gatt.configure(state="normal")
        self.btn_whitelist.configure(
            state="normal",
            text="Remove Whitelist" if dev.is_whitelisted else "Whitelist Device"
        )
        self._render_packet(address)
        self._refresh_device_list()

    def _render_packet(self, address: str):
        with self._lock:
            dev = self.devices.get(address)
        if not dev:
            return
        details = (
            f"=== RAW ADVERTISING PACKET REPORT ===\n"
            f"Device Name    : {dev.name}\n"
            f"MAC Address    : {dev.address}\n"
            f"Current RSSI   : {dev.rssi} dBm\n"
            f"Est. Distance  : ~{dev.estimated_distance_m} meters\n"
            f"Tx Power Level : {dev.tx_power if dev.tx_power is not None else 'Not Advertised'}\n"
            f"Trusted Status : {'Whitelisted' if dev.is_whitelisted else 'Unverified'}\n"
            f"Tracker Check  : {dev.tracker or 'Not a known tracker'}\n"
            f"Times Seen     : {dev.seen_count}\n"
            f"Last Seen      : {dev.last_seen}\n\n"
            f"--- Manufacturer Specific Data ---\n"
            f"Company ID (Hex) : {f'0x{dev.manufacturer_id:04X}' if dev.manufacturer_id is not None else 'None'}\n"
            f"Payload (Hex)    : {dev.manufacturer_hex or 'None'}\n\n"
            f"--- Advertised GATT Service UUIDs ---\n"
        )
        if dev.service_uuids:
            for u in dev.service_uuids:
                details += f"  • {u}\n"
        else:
            details += "  (No service UUIDs in primary advertisement)\n"

        current = self.packet_textbox.get("1.0", "end-1c")
        if current != details:
            self.packet_textbox.delete("1.0", "end")
            self.packet_textbox.insert("1.0", details)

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

    # ---------------------------------------------------------------- GATT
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
        threading.Thread(target=self._run_gatt_worker, args=(target, addr), daemon=True).start()

    def _run_gatt_worker(self, target, address: str):
        loop = asyncio.new_event_loop()
        try:
            asyncio.set_event_loop(loop)
            loop.run_until_complete(self._gatt_discover(target, address))
        finally:
            loop.close()

    async def _gatt_discover(self, target, address: str):
        try:
            async with BleakClient(target, timeout=15.0) as client:
                lines = [f"Connected to {address} (MTU: {client.mtu_size})\n", "=" * 44 + "\n"]
                for service in client.services:
                    lines.append(f"[SERVICE] {service.uuid}\n  Description: {service.description}\n")
                    for char in service.characteristics:
                        props = ", ".join(char.properties)
                        val_str = ""
                        if "read" in char.properties:
                            try:
                                raw = await client.read_gatt_char(char)
                                printable = ""
                                if raw and all(32 <= b < 127 for b in raw):
                                    printable = f' ("{raw.decode("ascii")}")'
                                val_str = f" | Value: {raw.hex().upper()}{printable}"
                            except Exception:
                                val_str = " | Value: <Read Protected>"
                        lines.append(f"  ├─ [CHAR] {char.uuid}\n  │    Props: [{props}]{val_str}\n")
                    lines.append("\n")
                output = "".join(lines)
            self._post(self._set_gatt_text, output)
        except Exception as e:
            msg = str(e) or e.__class__.__name__
            self._post(self._set_gatt_text,
                       f"GATT Connection Failed:\n{msg}\n\n"
                       "Tips: the device must be connectable and in range; some devices "
                       "need to be paired in Windows Bluetooth settings first.")
        finally:
            self._post(lambda: self.btn_connect_gatt.configure(state="normal", text="Connect & Discover GATT"))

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
                writer.writerow(["MAC_Address", "Name", "RSSI_dBm", "Est_Distance_m", "Tx_Power",
                                 "Manufacturer_ID", "Payload_Hex", "Service_UUIDs", "Tracker",
                                 "Whitelisted", "Times_Seen", "Timestamp"])
                for d in devices:
                    writer.writerow([
                        d.address, d.name, d.rssi, d.estimated_distance_m,
                        d.tx_power if d.tx_power is not None else "",
                        f"0x{d.manufacturer_id:04X}" if d.manufacturer_id is not None else "",
                        d.manufacturer_hex, " ".join(d.service_uuids), d.tracker,
                        d.is_whitelisted, d.seen_count, d.last_seen
                    ])
        except OSError as e:
            messagebox.showerror("Export Failed", f"Couldn't save the file:\n{e}")
            return
        messagebox.showinfo("Export Complete", f"Saved scan log to:\n{path}")

    def clear_devices(self):
        with self._lock:
            self.devices.clear()
        self.selected_address = None
        self.btn_connect_gatt.configure(state="disabled")
        self.btn_whitelist.configure(state="disabled")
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
        self._save_config()
        self.destroy()


def main():
    if "--self-test" in sys.argv:
        # Used by the build to confirm the packaged app starts: build the window, then exit.
        app = BluePulseDesktopApp()
        app.update()
        result = f"SELF-TEST OK {APP_VERSION} {FLAVOR} {DATA_DIR}"
        print(result)
        with open(os.path.join(DATA_DIR, "selftest.log"), "w", encoding="utf-8") as f:
            f.write(result + "\n")
        app.destroy()
        return
    app = BluePulseDesktopApp()
    app.mainloop()


if __name__ == "__main__":
    main()
