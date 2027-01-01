"""
Blue Pulse Desktop - Opt-in GitHub Releases updater with SHA-256 verification.
Copyright (C) 2026 Christopher Ferguson

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.
"""
from __future__ import annotations

import hashlib
import json
import os
import re
import subprocess
import sys
import urllib.request
from dataclasses import dataclass
from pathlib import Path
from typing import Any, Callable

RELEASES_API_URL = "https://api.github.com/repos/Kabifff/BluePulse/releases/latest"
RELEASES_PAGE_URL = "https://github.com/Kabifff/BluePulse/releases/latest"

UPDATE_MODE_MANUAL = "manual"
UPDATE_MODE_AUTO_CHECK = "auto_check"
UPDATE_MODE_AUTO_INSTALL = "auto_install"
VALID_UPDATE_MODES = (
    UPDATE_MODE_MANUAL,
    UPDATE_MODE_AUTO_CHECK,
    UPDATE_MODE_AUTO_INSTALL,
)

UPDATE_MODE_LABELS: dict[str, str] = {
    UPDATE_MODE_MANUAL: "Manual only (check when I click Check Now)",
    UPDATE_MODE_AUTO_CHECK: "Opt-in: Check for updates automatically (notify me)",
    UPDATE_MODE_AUTO_INSTALL: "Opt-in: Check for, download & install updates automatically",
}

UPDATE_INTERVAL_STARTUP_ONLY = "startup_only"
UPDATE_INTERVAL_6H = "6h"
UPDATE_INTERVAL_12H = "12h"
UPDATE_INTERVAL_24H = "24h"
UPDATE_INTERVAL_WEEKLY = "weekly"
VALID_UPDATE_INTERVALS = (
    UPDATE_INTERVAL_STARTUP_ONLY,
    UPDATE_INTERVAL_6H,
    UPDATE_INTERVAL_12H,
    UPDATE_INTERVAL_24H,
    UPDATE_INTERVAL_WEEKLY,
)

UPDATE_INTERVAL_SECONDS: dict[str, int] = {
    UPDATE_INTERVAL_STARTUP_ONLY: 0,
    UPDATE_INTERVAL_6H: 6 * 3600,
    UPDATE_INTERVAL_12H: 12 * 3600,
    UPDATE_INTERVAL_24H: 24 * 3600,
    UPDATE_INTERVAL_WEEKLY: 7 * 24 * 3600,
}

UPDATE_INTERVAL_LABELS: dict[str, str] = {
    UPDATE_INTERVAL_STARTUP_ONLY: "Startup only (no periodic check)",
    UPDATE_INTERVAL_6H: "Every 6 hours",
    UPDATE_INTERVAL_12H: "Every 12 hours",
    UPDATE_INTERVAL_24H: "Every 24 hours",
    UPDATE_INTERVAL_WEEKLY: "Once a week",
}


class UpdateError(RuntimeError):
    """Raised when checking, downloading, verifying, or installing a Blue Pulse update fails."""


@dataclass(frozen=True)
class LocalBuildInfo:
    version: str
    flavor: str  # "installed", "portable", or "source"
    is_frozen: bool
    exe_path: Path | None
    exe_sha256: str


@dataclass(frozen=True)
class ReleaseUpdateInfo:
    tag_name: str
    release_name: str
    version_label: str
    html_url: str
    notes: str
    asset_name: str
    download_url: str
    size_bytes: int
    sha256: str
    updated_at: str


@dataclass(frozen=True)
class UpdateCheckResult:
    update_available: bool
    local_info: LocalBuildInfo
    remote_info: ReleaseUpdateInfo | None
    summary: str
    skipped: bool = False


def normalize_update_mode(raw: Any) -> str:
    val = str(raw or "").strip().lower()
    if val in VALID_UPDATE_MODES:
        return val
    return UPDATE_MODE_MANUAL


def normalize_update_interval(raw: Any) -> str:
    val = str(raw or "").strip().lower()
    if val in VALID_UPDATE_INTERVALS:
        return val
    return UPDATE_INTERVAL_24H


def should_run_scheduled_check(
    mode: str,
    check_on_startup: bool,
    interval_key: str,
    last_check_ts: float,
    now_ts: float,
    is_startup: bool,
) -> bool:
    """Returns True when an opt-in automatic background update check is due."""
    if normalize_update_mode(mode) == UPDATE_MODE_MANUAL:
        return False
    interval_sec = UPDATE_INTERVAL_SECONDS[normalize_update_interval(interval_key)]
    if is_startup:
        if check_on_startup:
            return True
        if interval_sec > 0 and (last_check_ts <= 0 or (now_ts - last_check_ts) >= interval_sec):
            return True
        return False
    if interval_sec <= 0:
        return False
    return last_check_ts <= 0 or (now_ts - last_check_ts) >= interval_sec


def parse_semver(raw: str) -> tuple[int, int, int] | None:
    m = re.search(r"(\d+)\.(\d+)(?:\.(\d+))?", str(raw or ""))
    if not m:
        return None
    return (int(m.group(1)), int(m.group(2)), int(m.group(3) or 0))


def parse_sha256sums(text: str) -> dict[str, str]:
    sums: dict[str, str] = {}
    for line in str(text or "").splitlines():
        parts = line.strip().split()
        if len(parts) >= 2 and re.fullmatch(r"[0-9a-fA-F]{64}", parts[0]):
            fname = parts[-1].lstrip("*")
            sums[fname] = parts[0].lower()
    return sums


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        while chunk := fh.read(65536):
            h.update(chunk)
    return h.hexdigest().lower()


def load_local_build_info(current_version: str, flavor: str) -> LocalBuildInfo:
    is_frozen = bool(getattr(sys, "frozen", False))
    exe_path = Path(sys.executable).resolve() if is_frozen else None
    exe_sha256 = ""
    if is_frozen and flavor == "portable" and exe_path and exe_path.is_file():
        try:
            exe_sha256 = sha256_file(exe_path)
        except OSError:
            exe_sha256 = ""
    return LocalBuildInfo(
        version=current_version,
        flavor=flavor,
        is_frozen=is_frozen,
        exe_path=exe_path,
        exe_sha256=exe_sha256,
    )


def select_windows_asset(assets: list[dict[str, Any]], flavor: str) -> dict[str, Any] | None:
    """Picks BluePulse-Setup-*.exe for installed builds or BluePulse-Portable-*.exe for portable builds."""
    want_setup = flavor == "installed"
    needle = "setup" if want_setup else "portable"
    for asset in assets:
        name = str(asset.get("name", "")).lower()
        if name.endswith(".exe") and needle in name:
            return asset
    for asset in assets:
        name = str(asset.get("name", "")).lower()
        if not name.endswith(".exe"):
            continue
        if want_setup and "portable" not in name:
            return asset
        if not want_setup and "setup" not in name:
            return asset
    return None


def _extract_asset_sha256(asset: dict[str, Any], assets: list[dict[str, Any]], headers: dict[str, str]) -> str:
    digest = str(asset.get("digest") or "").strip()
    if digest.lower().startswith("sha256:"):
        hex_val = digest.split(":", 1)[1].strip().lower()
        if re.fullmatch(r"[0-9a-f]{64}", hex_val):
            return hex_val
    sums_asset = next(
        (a for a in assets if str(a.get("name", "")).upper() in ("SHA256SUMS.TXT", "SHA256SUMS")),
        None,
    )
    if sums_asset and sums_asset.get("browser_download_url"):
        try:
            req = urllib.request.Request(sums_asset["browser_download_url"], headers=headers)
            with urllib.request.urlopen(req, timeout=15) as resp:
                sums = parse_sha256sums(resp.read().decode("utf-8", errors="ignore"))
                return sums.get(str(asset.get("name", "")), "")
        except Exception:
            pass
    return ""


def parse_release_document(
    doc: dict[str, Any],
    flavor: str,
    sha256_override: str = "",
) -> ReleaseUpdateInfo:
    assets = doc.get("assets") or []
    asset = select_windows_asset(assets, flavor=flavor)
    if not asset or not asset.get("browser_download_url"):
        edition = "Setup Installer" if flavor == "installed" else "Portable"
        raise UpdateError(f"Latest GitHub release does not contain a Windows {edition} binary.")

    tag_name = str(doc.get("tag_name") or "").strip() or "latest"
    release_name = str(doc.get("name") or tag_name).strip()
    sem = parse_semver(tag_name) or parse_semver(release_name)
    version_label = f"v{sem[0]}.{sem[1]}.{sem[2]}" if sem else tag_name

    sha_val = sha256_override
    if not sha_val:
        digest = str(asset.get("digest") or "").strip()
        if digest.lower().startswith("sha256:"):
            sha_val = digest.split(":", 1)[1].strip().lower()

    updated_at = str(asset.get("updated_at") or doc.get("published_at") or "").strip()
    return ReleaseUpdateInfo(
        tag_name=tag_name,
        release_name=release_name,
        version_label=version_label,
        html_url=str(doc.get("html_url") or RELEASES_PAGE_URL),
        notes=str(doc.get("body") or "").strip(),
        asset_name=str(asset.get("name") or ""),
        download_url=str(asset["browser_download_url"]),
        size_bytes=int(asset.get("size") or 0),
        sha256=sha_val,
        updated_at=updated_at,
    )


def evaluate_update_availability(
    local_info: LocalBuildInfo,
    remote_info: ReleaseUpdateInfo,
    config: dict[str, Any] | None = None,
) -> UpdateCheckResult:
    cfg = config or {}
    remote_id = (remote_info.sha256 or remote_info.tag_name).lower()
    skipped_id = str(cfg.get("skipped_update_id", "")).strip().lower()
    last_installed_sha = str(cfg.get("last_installed_update_sha256", "")).strip().lower()
    is_skipped = bool(skipped_id and remote_id == skipped_id)

    if local_info.exe_sha256 and remote_info.sha256 and local_info.exe_sha256 == remote_info.sha256:
        return UpdateCheckResult(False, local_info, remote_info, f"Up to date — running latest {remote_info.version_label}.")

    if remote_info.sha256 and last_installed_sha and remote_info.sha256 == last_installed_sha:
        return UpdateCheckResult(False, local_info, remote_info, f"Up to date — installed {remote_info.version_label}.")

    local_sem = parse_semver(local_info.version)
    remote_sem = parse_semver(remote_info.tag_name) or parse_semver(remote_info.release_name)
    if local_sem and remote_sem:
        if remote_sem > local_sem:
            return UpdateCheckResult(
                True,
                local_info,
                remote_info,
                f"Update available: {remote_info.version_label} (current: v{local_info.version}).",
                skipped=is_skipped,
            )
        return UpdateCheckResult(False, local_info, remote_info, f"Up to date — Blue Pulse v{local_info.version} is current.")

    return UpdateCheckResult(False, local_info, remote_info, f"Up to date (v{local_info.version}).")


def check_for_updates(
    current_version: str,
    flavor: str,
    config: dict[str, Any] | None = None,
    api_url: str = RELEASES_API_URL,
) -> UpdateCheckResult:
    local_info = load_local_build_info(current_version, flavor)
    headers = {
        "User-Agent": f"BluePulse-Windows/{current_version}",
        "Accept": "application/vnd.github+json",
    }
    try:
        req = urllib.request.Request(api_url, headers=headers)
        with urllib.request.urlopen(req, timeout=20) as resp:
            doc = json.loads(resp.read().decode("utf-8"))
    except Exception as exc:
        raise UpdateError(f"Could not check GitHub Releases for updates: {exc}") from exc

    assets = doc.get("assets") or []
    asset = select_windows_asset(assets, flavor=flavor)
    sha_hex = _extract_asset_sha256(asset, assets, headers) if asset else ""
    remote_info = parse_release_document(doc, flavor=flavor, sha256_override=sha_hex)
    return evaluate_update_availability(local_info, remote_info, config=config)


def download_update_asset(
    release: ReleaseUpdateInfo,
    updates_dir: Path,
    on_progress: Callable[[float, str], None] | None = None,
    is_cancelled: Callable[[], bool] | None = None,
) -> Path:
    updates_dir.mkdir(parents=True, exist_ok=True)
    safe_name = Path(release.asset_name or "BluePulse-Update.exe").name
    final_path = updates_dir / safe_name
    part_path = updates_dir / f"{safe_name}.part"

    req = urllib.request.Request(release.download_url, headers={"User-Agent": "BluePulse-Windows-Updater"})
    h = hashlib.sha256()

    try:
        with urllib.request.urlopen(req, timeout=60) as resp, part_path.open("wb") as out:
            total = int(resp.headers.get("Content-Length") or release.size_bytes or 0)
            done = 0
            while True:
                if is_cancelled and is_cancelled():
                    raise UpdateError("Update download cancelled.")
                chunk = resp.read(65536)
                if not chunk:
                    break
                out.write(chunk)
                h.update(chunk)
                done += len(chunk)
                if on_progress:
                    frac = (done / float(total)) if total > 0 else 0.5
                    mb_done = done / (1024 * 1024)
                    mb_tot = total / (1024 * 1024) if total > 0 else 0.0
                    lbl = (
                        f"Downloading {safe_name}: {mb_done:.1f} / {mb_tot:.1f} MB"
                        if mb_tot > 0
                        else f"Downloading {safe_name}: {mb_done:.1f} MB"
                    )
                    on_progress(min(0.95, frac * 0.95), lbl)
    except Exception:
        try:
            if part_path.exists():
                part_path.unlink()
        except OSError:
            pass
        raise

    actual_sha = h.hexdigest().lower()
    expected_sha = release.sha256.strip().lower()
    if expected_sha and actual_sha != expected_sha:
        try:
            part_path.unlink()
        except OSError:
            pass
        raise UpdateError(
            f"SHA-256 verification failed for {safe_name} "
            f"(expected {expected_sha[:12]}..., got {actual_sha[:12]}...)."
        )

    if final_path.exists():
        try:
            final_path.unlink()
        except OSError:
            pass
    part_path.replace(final_path)
    if on_progress:
        on_progress(1.0, f"Verified {safe_name} (SHA-256 OK)")
    return final_path


def build_portable_swap_script(pid: int, new_exe: Path, target_exe: Path) -> str:
    """Batch helper that waits for PID exit, swaps portable BluePulse-Portable.exe safely, and relaunches."""
    new_str = str(new_exe.resolve())
    tgt_str = str(target_exe.resolve())
    bak_str = f"{tgt_str}.bak"
    return (
        "@echo off\r\n"
        "setlocal\r\n"
        f"set PID={int(pid)}\r\n"
        f"set NEW_EXE={new_str}\r\n"
        f"set TARGET_EXE={tgt_str}\r\n"
        f"set BACKUP_EXE={bak_str}\r\n"
        "set /a TRIES=0\r\n"
        ":waitloop\r\n"
        'tasklist /FI "PID eq %PID%" 2>NUL | find /I "%PID%" >NUL\r\n'
        "if not errorlevel 1 (\r\n"
        "  set /a TRIES+=1\r\n"
        "  if %TRIES% LSS 40 (\r\n"
        "    timeout /t 1 /nobreak >NUL\r\n"
        "    goto waitloop\r\n"
        "  )\r\n"
        ")\r\n"
        'if exist "%BACKUP_EXE%" del /f /q "%BACKUP_EXE%" >NUL 2>&1\r\n'
        'move /y "%TARGET_EXE%" "%BACKUP_EXE%" >NUL 2>&1\r\n'
        'move /y "%NEW_EXE%" "%TARGET_EXE%" >NUL 2>&1\r\n'
        "if errorlevel 1 (\r\n"
        '  if exist "%BACKUP_EXE%" move /y "%BACKUP_EXE%" "%TARGET_EXE%" >NUL 2>&1\r\n'
        "  exit /b 1\r\n"
        ")\r\n"
        'if exist "%BACKUP_EXE%" del /f /q "%BACKUP_EXE%" >NUL 2>&1\r\n'
        'start "" "%TARGET_EXE%"\r\n'
        'del /f /q "%~f0" >NUL 2>&1\r\n'
    )


def build_nsis_installer_script(
    pid: int,
    installer_exe: Path,
    relaunch_exe: Path | None,
    silent: bool = False,
) -> str:
    """Batch helper that waits for PID exit, runs the NSIS Setup installer (/S when silent), and relaunches."""
    inst_str = str(installer_exe.resolve())
    flag_str = " /S" if silent else ""
    relaunch_line = f'start "" "{relaunch_exe.resolve()}"\r\n' if relaunch_exe is not None else ""
    return (
        "@echo off\r\n"
        "setlocal\r\n"
        f"set PID={int(pid)}\r\n"
        "set /a TRIES=0\r\n"
        ":waitloop\r\n"
        'tasklist /FI "PID eq %PID%" 2>NUL | find /I "%PID%" >NUL\r\n'
        "if not errorlevel 1 (\r\n"
        "  set /a TRIES+=1\r\n"
        "  if %TRIES% LSS 40 (\r\n"
        "    timeout /t 1 /nobreak >NUL\r\n"
        "    goto waitloop\r\n"
        "  )\r\n"
        ")\r\n"
        f'"{inst_str}"{flag_str}\r\n'
        "if errorlevel 1 exit /b 1\r\n"
        f"{relaunch_line}"
        'del /f /q "%~f0" >NUL 2>&1\r\n'
    )


def launch_windows_update_install(
    downloaded_path: Path,
    local_info: LocalBuildInfo,
    updates_dir: Path,
    silent: bool = False,
) -> str:
    if os.name != "nt" or not local_info.is_frozen:
        return "downloaded_only"

    creation_flags = getattr(subprocess, "DETACHED_PROCESS", 0) | getattr(subprocess, "CREATE_NO_WINDOW", 0)

    if local_info.flavor == "portable" and local_info.exe_path is not None:
        script_path = updates_dir / "apply_portable_update.cmd"
        script_path.write_text(
            build_portable_swap_script(os.getpid(), downloaded_path, local_info.exe_path),
            encoding="utf-8",
        )
        subprocess.Popen(["cmd.exe", "/c", str(script_path)], creationflags=creation_flags, close_fds=True)
        return "restart_required"

    script_path = updates_dir / "apply_setup_update.cmd"
    script_path.write_text(
        build_nsis_installer_script(os.getpid(), downloaded_path, local_info.exe_path, silent=silent),
        encoding="utf-8",
    )
    subprocess.Popen(["cmd.exe", "/c", str(script_path)], creationflags=creation_flags, close_fds=True)
    return "restart_required"
