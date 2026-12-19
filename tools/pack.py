#!/usr/bin/env python3
"""Create a format-2 IntegApp archive from a mini-app directory."""
import argparse
import json
import re
import shutil
from urllib.parse import urlsplit
import sys
import tempfile
import zipfile
from decimal import Decimal
from pathlib import Path

MIB = 1024 * 1024
GIB = 1024 * MIB
EXTENSIONS = {"json", "png", "txt"}
PACKAGE_LIMIT = 2 * GIB
EXTRACT_LIMIT = 4 * GIB
PACKED_RESOURCE_LIMIT = GIB
DOWNLOAD_LIMIT = 16 * GIB
MANIFEST_LIMIT = MIB
PACKAGE_ENTRY_LIMIT = 16_384
INSTALL_OPTION_LIMIT = 64
DOWNLOAD_ENTRY_LIMIT = 256
LOCAL_KEY = re.compile(r"[A-Za-z0-9][A-Za-z0-9_.-]{0,79}")
CAPABILITIES = {"camera", "notifications", "clipboard", "fileRead", "fileWrite", "shizuku", "dhizuku", "root"}
ACTION_PERMISSION = {
    "script.run": None,
    "graphics.benchmark": None,
    "root.info": "root",
    "storage.save": None,
    "storage.load": None,
    "clipboard.copy": "clipboard",
    "notifications.show": "notifications",
    "camera.preview": "camera",
    "file.read": "fileRead",
    "file.write": "fileWrite",
    "shizuku.info": "shizuku",
    "dhizuku.info": "dhizuku",
}
SEGMENT = re.compile(r"[A-Za-z0-9][A-Za-z0-9_.-]{0,63}")
APP_ID = re.compile(r"[a-z][a-z0-9]*(?:[.-][a-z0-9]+)+")


def text(record, key, limit=None, optional=False):
    value = record.get(key, "" if optional else None)
    if not isinstance(value, str):
        raise ValueError(f"invalid {key}")
    if (not optional and not value.strip()) or (limit is not None and len(value.encode("utf-16-le")) // 2 > limit):
        raise ValueError(f"invalid {key}")
    if any(ord(c) < 32 or 127 <= ord(c) <= 159 or c in "\u202a\u202b\u202c\u202d\u202e\u2066\u2067\u2068\u2069" for c in value):
        raise ValueError(f"invalid {key}")
    return value.strip()


def read_json(path):
    def unique_keys(pairs):
        result = {}
        for key, value in pairs:
            if key in result:
                raise ValueError(f"duplicate JSON key in {path.name}: {key}")
            result[key] = value
        return result

    return json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique_keys)


def validate_manifest(entries):
    if "manifest.json" not in entries:
        raise ValueError("manifest.json is required at the package root")
    manifest = read_json(entries["manifest.json"])
    if not isinstance(manifest, dict) or type(manifest.get("format")) is not int or manifest["format"] != 2:
        raise ValueError("manifest.json must contain format: 2")

    if not APP_ID.fullmatch(text(manifest, "id", 80)):
        raise ValueError("invalid id, expected a name such as com.example.notes")
    text(manifest, "name", 48)
    text(manifest, "version", 40)
    if "debuggable" in manifest and type(manifest["debuggable"]) is not bool:
        raise ValueError("debuggable must be a boolean")
    text(manifest, "description", 240, optional=True)
    entry = text(manifest, "entry", 200)
    if entry == "manifest.json" or entry not in entries or Path(entry).suffix.lower() != ".json":
        raise ValueError("entry must identify a packaged JSON layout")
    icon = text(manifest, "icon", 200, optional=True)
    if icon:
        if icon not in entries or Path(icon).suffix.lower() != ".png":
            raise ValueError("icon must identify a packaged PNG file")
        with entries[icon].open("rb") as source:
            header = source.read(24)
        if len(header) != 24 or header[:8] != b"\x89PNG\r\n\x1a\n" or header[12:16] != b"IHDR":
            raise ValueError("invalid PNG icon")
        if any(not 1 <= int.from_bytes(header[offset:offset + 4], "big") <= 512 for offset in (16, 20)):
            raise ValueError("icon dimensions must be between 1 and 512 pixels")
    permissions = manifest.get("permissions", [])
    if not isinstance(permissions, list) or not all(isinstance(p, str) and p in CAPABILITIES for p in permissions):
        raise ValueError("unsupported permission")
    if len(set(permissions)) != len(permissions):
        raise ValueError("duplicate permission")
    validate_install(manifest, entries)
    validate_layout(entries[entry], permissions, entries)


def valid_path(path, limit=200):
    return 1 <= len(path) <= limit and all(SEGMENT.fullmatch(part) for part in path.split("/"))


def records(source, key, maximum):
    values = source.get(key, [])
    if not isinstance(values, list) or len(values) > maximum or any(not isinstance(v, dict) for v in values):
        raise ValueError(f"invalid {key} array")
    return values


def validate_install(manifest, entries):
    if "license" in manifest:
        license = manifest["license"]
        if not isinstance(license, dict):
            raise ValueError("license must be an object")
        text(license, "title", 100)
        path = text(license, "file", 200)
        if not path.lower().endswith(".txt") or path not in entries or not 1 <= entries[path].stat().st_size <= 65536:
            raise ValueError("license must identify a packaged TXT file of up to 64 KiB")
        if not entries[path].read_text(encoding="utf-8").strip():
            raise ValueError("license text is blank")

    option_ids = set()
    for option in records(manifest, "options", INSTALL_OPTION_LIMIT):
        key = text(option, "id", 80)
        if not LOCAL_KEY.fullmatch(key) or key in option_ids or type(option.get("default", False)) is not bool:
            raise ValueError("invalid or duplicate install option")
        text(option, "label", 120)
        option_ids.add(key)

    paths = set()
    total = 0
    for item in records(manifest, "downloads", DOWNLOAD_ENTRY_LIMIT):
        path = text(item, "path", 190)
        size = item.get("bytes")
        address = text(item, "url", 2048)
        url = urlsplit(address)
        # As in java.net.URI, brackets must be escaped in paths, not in IPv6 hosts.
        # Accessing .port also validates numeric syntax and the upper bound.
        if (url.scheme != "https" or not url.hostname or url.username is not None or url.port == 0
                or "[" in url.path or "]" in url.path
                or "#" in address or any(c.isspace() for c in address)
                or re.search(r'%(?![0-9a-fA-F]{2})|[<>"{}|\\^`]', address)):
            raise ValueError("invalid HTTPS download URL")
        if not valid_path(path, 190) or path in paths or type(size) is not int or not 1 <= size <= DOWNLOAD_LIMIT:
            raise ValueError("invalid download path or size")
        if not re.fullmatch(r"[0-9a-fA-F]{64}", text(item, "sha256", 64)):
            raise ValueError("download requires a valid SHA-256")
        option = text(item, "option", 80, optional=True)
        if option and option not in option_ids:
            raise ValueError("download references unknown option")
        paths.add(path)
        total += size
    if total > DOWNLOAD_LIMIT:
        raise ValueError(f"downloads exceed the {DOWNLOAD_LIMIT // GIB} GiB limit")
    if any(any(str(parent) in paths for parent in Path(path).parents) for path in paths):
        raise ValueError("download paths overlap")


# Keep these argument shapes in sync with loadScripts in AppScript.kt.
SCRIPT_UNARY = {"field.set", "text.trim", "text.length", "text.upper", "text.lower"}
SCRIPT_MATH = {"math.add", "math.subtract", "math.multiply", "math.divide"}
SCRIPT_COMPARE = {"if.greater", "if.less"}
SCRIPT_ARGUMENTS = {
    **dict.fromkeys(SCRIPT_UNARY, ("target", "value")),
    **dict.fromkeys(SCRIPT_MATH | {"text.concat"}, ("target", "value", "other")),
    **dict.fromkeys(SCRIPT_COMPARE | {"if.equal", "if.contains"}, ("value", "other", "skip")),
    "if.blank": ("value", "skip"),
    "data.get": ("key", "target"),
    "data.put": ("key", "value"),
    "data.remove": ("key",),
    "option.get": ("key", "target"),
    "asset.text": ("path", "target"),
    "status": ("value",),
}
SCRIPT_DECIMAL = re.compile(r"[+-]?(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)")


def validate_scripts(path, fields):
    if path.suffix.lower() != ".json" or not 1 <= path.stat().st_size <= 131072:
        raise ValueError("script definitions must be a JSON file of up to 128 KiB")
    contents = read_json(path)
    groups = contents.get("scripts") if isinstance(contents, dict) else None
    if not isinstance(groups, dict) or not 1 <= len(groups) <= 48:
        raise ValueError("expected 1 to 48 scripts")

    def value(data, op, argument):
        if isinstance(data, dict) and list(data) == ["field"] and text(data, "field", 40) in fields:
            return
        if not isinstance(data, str) or len(data.encode("utf-16-le")) // 2 > 8192:
            raise ValueError("invalid script value")
        if op in SCRIPT_MATH or op in SCRIPT_COMPARE:
            number = data.strip(" \t\r\n")
            if len(number) > 128 or not SCRIPT_DECIMAL.fullmatch(number):
                raise ValueError(f"invalid decimal {argument} for {op}")
            if op == "math.divide" and argument == "other" and Decimal(number).is_zero():
                raise ValueError("division by zero")

    for name, steps in groups.items():
        if not LOCAL_KEY.fullmatch(name) or not isinstance(steps, list) or not 1 <= len(steps) <= 64:
            raise ValueError("invalid script name or step count")
        for index, step in enumerate(steps):
            if not isinstance(step, dict):
                raise ValueError("script step must be an object")
            op = text(step, "op", 48)
            if op != step["op"] or op not in SCRIPT_ARGUMENTS:
                raise ValueError("unknown script operation")
            for argument in SCRIPT_ARGUMENTS[op]:
                if argument == "target" and text(step, "target", 40) not in fields:
                    raise ValueError("script target must identify an input")
                if argument == "key" and not LOCAL_KEY.fullmatch(text(step, "key", 80)):
                    raise ValueError("invalid script data key")
                if argument == "path" and not valid_path(text(step, "path", 190), 190):
                    raise ValueError("invalid script asset path")
                if argument in {"value", "other"}:
                    value(step.get(argument), op, argument)
                if argument == "skip":
                    skip = step.get("skip")
                    if type(skip) is not int or not 1 <= skip < len(steps) - index:
                        raise ValueError("script may only skip forward")
    return groups


def validate_layout(path, permissions, entries):
    layout = read_json(path)
    widgets = layout.get("widgets") if isinstance(layout, dict) else None
    if not isinstance(widgets, list):
        raise ValueError("layout must contain a widgets array")
    if not all(isinstance(widget, dict) for widget in widgets):
        raise ValueError("each widget must be an object")
    fields = {}
    for widget in widgets:
        kind = text(widget, "type", 32)
        if kind not in ("heading", "text", "input", "button", "image"):
            raise ValueError("unknown widget type")
        if kind in {"heading", "text"}:
            text(widget, "text")
        if kind == "image":
            if not valid_path(text(widget, "path", 190), 190):
                raise ValueError("invalid image path")
            text(widget, "label")
        if kind == "input":
            text(widget, "label")
            if "storageKey" in widget:
                text(widget, "storageKey", 80)
            key = text(widget, "id", 40)
            if not isinstance(key, str) or not re.fullmatch(r"[a-zA-Z][a-zA-Z0-9_]{0,39}", key) or key in fields:
                raise ValueError("invalid or duplicate input ID")
            lines = widget.get("lines", 1)
            if type(lines) is not int or not 1 <= lines <= 2_147_483_647:
                raise ValueError("invalid input lines")
            fields[key] = widget
    script_path = text(layout, "scripts", 200, optional=True)
    scripts = validate_scripts(entries[script_path], fields) if script_path in entries else {}
    if "scripts" in layout and not scripts:
        raise ValueError("layout scripts must identify a packaged script file")
    for widget in widgets:
        if text(widget, "type", 32) != "button":
            continue
        text(widget, "label")
        action = text(widget, "action", 48)
        if action == "notifications.show":
            text(widget, "text", 240)
        if not isinstance(action, str) or action not in ACTION_PERMISSION:
            raise ValueError("unknown button action")
        if action == "script.run" and text(widget, "script", 80) not in scripts:
            raise ValueError("button references an unknown script")
        permission = ACTION_PERMISSION[action]
        if permission and permission not in permissions:
            raise ValueError(f"missing permission declaration for {action}")
        if action in {"storage.save", "storage.load", "clipboard.copy", "file.read", "file.write"}:
            target = text(widget, "target", 40)
            if not isinstance(target, str) or target not in fields:
                raise ValueError("button target must identify an input")
            if action.startswith("storage.") and not fields[target].get("storageKey"):
                raise ValueError("storage target must declare storageKey")


def pack(source, output):
    source, output = source.resolve(), output.resolve()
    if not source.is_dir():
        raise ValueError("source is not a directory")
    if output.suffix.lower() != ".integapp" or output.is_relative_to(source):
        raise ValueError("output must be an .integapp file outside the source directory")

    entries = {}
    total = 0
    for item in sorted(source.rglob("*")):
        if item.is_symlink():
            raise ValueError(f"symbolic links are forbidden: {item}")
        if item.is_dir():
            continue
        name = item.relative_to(source).as_posix()
        if not valid_path(name):
            raise ValueError(f"invalid package path: {name}")
        data = name.startswith("data/")
        if not item.is_file() or (not data and item.suffix[1:].lower() not in EXTENSIONS):
            raise ValueError(f"unsupported file: {name}")
        size = item.stat().st_size
        limit = MANIFEST_LIMIT if name == "manifest.json" else (PACKED_RESOURCE_LIMIT if data else 8 * MIB)
        total += size
        if size > limit or total > EXTRACT_LIMIT or len(entries) >= PACKAGE_ENTRY_LIMIT:
            raise ValueError("uncompressed package exceeds its size limits")
        entries[name] = item

    validate_manifest(entries)
    with tempfile.NamedTemporaryFile(dir=output.parent, delete=False) as temporary:
        temporary_path = Path(temporary.name)
    try:
        with zipfile.ZipFile(temporary_path, "w") as archive:
            for name, item in entries.items():
                info = zipfile.ZipInfo(name)
                info.compress_type = zipfile.ZIP_DEFLATED
                with item.open("rb") as source_file, archive.open(info, "w") as compressed:
                    shutil.copyfileobj(source_file, compressed, 64 * 1024)
        if temporary_path.stat().st_size > PACKAGE_LIMIT:
            raise ValueError(f"compressed package is larger than {PACKAGE_LIMIT // GIB} GiB")
        temporary_path.replace(output)
    finally:
        temporary_path.unlink(missing_ok=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    try:
        pack(args.source, args.output)
    except (OSError, ValueError) as error:
        sys.exit(f"pack: {error}")
    print(args.output)
