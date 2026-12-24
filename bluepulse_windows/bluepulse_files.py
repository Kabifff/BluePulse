"""
Blue Pulse Desktop - reading and writing the app's files (settings, scan log)
Copyright (C) 2026 Christopher Ferguson

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.
"""
import json
import os

DEFAULT_CONFIG = {"theme": "Dark", "oled": False, "whitelist": [], "favorites": {},
                  "alert_favorites": True, "alert_new": False}


def load_config(path: str) -> dict:
    """The saved settings over the defaults. A damaged file is set aside as config.json.bad, not overwritten."""
    config = {**DEFAULT_CONFIG, "whitelist": [], "favorites": {}}
    try:
        with open(path, "r", encoding="utf-8") as f:
            saved = json.load(f)
        if not isinstance(saved, dict):
            raise ValueError("settings aren't a JSON object")
    except FileNotFoundError:
        return config
    except OSError:
        return config  # can't be read right now; that doesn't make it damaged
    except ValueError:  # not JSON, or not text
        try:
            os.replace(path, path + ".bad")
        except OSError:
            pass
        return config
    # Values of the wrong kind (a hand-edited file) would stop the app from starting.
    config.update({k: v for k, v in saved.items() if k not in DEFAULT_CONFIG or isinstance(v, type(DEFAULT_CONFIG[k]))})
    config["favorites"] = {a: f for a, f in config["favorites"].items() if isinstance(f, dict)}
    config["whitelist"] = [a for a in config["whitelist"] if isinstance(a, str)]
    return config


def save_config(path: str, config: dict) -> None:
    """Writes a new file and swaps it in, so a crash or a full disk can't leave half a file behind."""
    text = json.dumps(config, indent=2)
    tmp = path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        f.write(text)
        f.flush()
        os.fsync(f.fileno())
    os.replace(tmp, path)


def csv_text(value):
    """Device names come from anyone in radio range, and a spreadsheet runs text that starts with = + - or @
    as a formula. Such text gets a leading apostrophe; numbers and everything else stay as they are."""
    if not isinstance(value, str) or not value or value[0] not in "=+-@\t\r":
        return value
    try:
        float(value)
        return value
    except ValueError:
        return "'" + value
