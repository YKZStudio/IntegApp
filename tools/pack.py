#!/usr/bin/env python3
"""Create a format-2 IntegApp archive from a mini-app directory."""
import argparse
import base64
import hashlib
import json
import subprocess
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
SIGNATURE_PATH = "META-INF/signature.txt"
CAPABILITIES = {"https", "camera", "notifications", "clipboard", "fileRead", "fileWrite", "shizuku", "dhizuku", "root"}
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


def localized_values(value):
    if isinstance(value, str):
        return [value]
    if not isinstance(value, dict) or "default" not in value or len(value) > 64:
        raise ValueError("localized text requires a default translation")
    if len({tag.lower() for tag in value}) != len(value) or any(
            len(tag) > 63 or not re.fullmatch(r"[a-zA-Z]{2,8}(?:-[a-zA-Z0-9]{1,8})*", tag)
            or not isinstance(label, str) for tag, label in value.items()):
        raise ValueError("invalid language tag or translation")
    return [value["default"]] + [v for k, v in value.items() if k != "default"]


def localized_text(record, key, limit=None, optional=False):
    values = localized_values(record.get(key, "" if optional else None))
    return [text({key: item}, key, limit, optional) for item in values][0]


def read_json(path, *, bounded=False):
    def unique_keys(pairs):
        result = {}
        for key, value in pairs:
            if key in result:
                raise ValueError(f"duplicate JSON key in {path.name}: {key}")
            result[key] = value
        return result

    def invalid_number(token):
        raise ValueError(f"invalid JSON number in {path.name}")

    def number(token):
        if len(token) > 128 or not -128 <= Decimal(token).as_tuple().exponent <= 128:
            invalid_number(token)
        return float(token) if any(c in token for c in '.eE') else int(token)

    def check_container(item, depth=0):
        if isinstance(item, (dict, list)):
            if depth >= 16 or len(item) > 512:
                raise ValueError(f"oversized or deeply nested JSON in {path.name}")
            for value in item.values() if isinstance(item, dict) else item:
                check_container(value, depth + 1)

    # The Android layout uses a streaming reader; its widgets array can exceed 512.
    try:
        value = json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique_keys,
                           parse_constant=invalid_number, parse_int=number if bounded else int,
                           parse_float=number if bounded else float)
    except (RecursionError, ArithmeticError) as exc:
        raise ValueError(f"invalid JSON in {path.name}") from exc
    if bounded:
        check_container(value)
    return value


def validate_manifest(entries):
    if "manifest.json" not in entries:
        raise ValueError("manifest.json is required at the package root")
    manifest = read_json(entries["manifest.json"], bounded=True)
    if not isinstance(manifest, dict) or type(manifest.get("format")) is not int or manifest["format"] != 2:
        raise ValueError("manifest.json must contain format: 2")

    if not APP_ID.fullmatch(text(manifest, "id", 80)):
        raise ValueError("invalid id, expected a name such as com.example.notes")
    localized_text(manifest, "name", 48)
    text(manifest, "version", 40)
    text(manifest, "author", 100, optional=True)
    if "signingKey" in manifest or SIGNATURE_PATH in entries:
        raise ValueError("signature fields are reserved; use --sign-key")
    for note in localized_values(manifest.get("changelog", "")):
        text({"changelog": note.replace("\n", " ")}, "changelog", 4096, optional=True)
    validate_migrations(manifest)
    if "debuggable" in manifest and type(manifest["debuggable"]) is not bool:
        raise ValueError("debuggable must be a boolean")
    localized_text(manifest, "description", 240, optional=True)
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


def validate_migrations(manifest):
    def version(n):
        return type(n) is int and 1 <= n <= 10000

    def key(s):
        return isinstance(s, str) and s.strip() and len(s.encode("utf-16-le")) <= 200

    if not version(manifest.get("dataVersion", 1)):
        raise ValueError("invalid dataVersion")
    seen = set()
    for step in records(manifest, "migrations", 64):
        a, b = step.get("from"), step.get("to")
        if (not version(a) or not version(b) or abs(a - b) != 1 or (a, b) in seen
                or set(step) - {"from", "to", "rename", "defaults"}):
            raise ValueError("expected a unique adjacent migration")
        seen.add((a, b))
        for name in ("rename", "defaults"):
            mapping = step.get(name, {})
            if (not isinstance(mapping, dict) or len(mapping) > 512 or any(
                    not key(k) or not isinstance(v, str) or len(v.encode("utf-16-le")) > 131072
                    or (name == "rename" and not key(v)) for k, v in mapping.items())):
                raise ValueError(f"invalid migration {name}")
            if name == "rename" and len(set(mapping.values())) != len(mapping):
                raise ValueError("duplicate rename target")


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
    **dict.fromkeys(SCRIPT_UNARY | {"json.keys", "array.length"}, ("target", "value")),
    **dict.fromkeys(SCRIPT_MATH | {"text.concat", "array.append"}, ("target", "value", "other")),
    "json.get": ("target", "value", "key"),
    "json.set": ("target", "value", "key", "other"),
    "array.get": ("target", "value", "index"),
    "array.set": ("target", "value", "index", "other"),
    "loop.repeat": ("count", "steps"),
    "https.get": ("url", "target"),
    "https.post": ("url", "body", "target"),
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


def validate_script_url(address):
    url = urlsplit(address)
    if (len(address.encode('utf-16-le')) // 2 > 2048 or url.scheme != 'https' or not url.hostname
            or '@' in url.netloc or url.port == 0 or '#' in address or '[' in url.path or ']' in url.path
            or any(c.isspace() or ord(c) < 32 or 127 <= ord(c) <= 159 for c in address)
            or re.search(r'%(?![0-9a-fA-F]{2})|[<>"{}|\\^`]', address)):
        raise ValueError('invalid script HTTPS URL')


def validate_scripts(path, fields, permissions=()):
    if path.suffix.lower() != ".json" or not 1 <= path.stat().st_size <= 131072:
        raise ValueError("script definitions must be a JSON file of up to 128 KiB")
    contents = read_json(path, bounded=True)
    groups = contents.get("scripts") if isinstance(contents, dict) else None
    if not isinstance(groups, dict) or not 1 <= len(groups) <= 48:
        raise ValueError("expected 1 to 48 scripts")

    def value(data, op, argument):
        if isinstance(data, dict) and "field" in data:
            if len(data) != 1 or text(data, "field", 40) not in fields:
                raise ValueError("unknown or ambiguous script field reference")
            return
        if argument in {"count", "index"} and type(data) is int:
            data = str(data)
        for literal in localized_values(data):
            if len(literal.encode("utf-16-le")) // 2 > 8192:
                raise ValueError("invalid script value")
            if op in SCRIPT_MATH or op in SCRIPT_COMPARE:
                number = literal.strip(" \t\r\n")
                if len(number) > 128 or not SCRIPT_DECIMAL.fullmatch(number):
                    raise ValueError(f"invalid decimal {argument} for {op}")
                if op == "math.divide" and argument == "other" and Decimal(number).is_zero():
                    raise ValueError("division by zero")
            if argument in {"index", "count"}:
                maximum = 511 if argument == "index" else 64
                if not re.fullmatch(r"[0-9]{1,3}", literal) or int(literal) > maximum:
                    raise ValueError(f"invalid script {argument}")
            if argument == "url":
                validate_script_url(literal)
            if argument == "body" and len(literal.encode("utf-8")) > 8192:
                raise ValueError("HTTPS body exceeds 8 KiB")

    for name, steps in groups.items():
        if not LOCAL_KEY.fullmatch(name) or not isinstance(steps, list) or not 1 <= len(steps) <= 64:
            raise ValueError("invalid script name or step count")
        for index, step in enumerate(steps):
            if not isinstance(step, dict):
                raise ValueError("script step must be an object")
            op = text(step, "op", 48)
            if op != step["op"] or op not in SCRIPT_ARGUMENTS:
                raise ValueError("unknown script operation")
            if op.startswith("https.") and "https" not in permissions:
                raise ValueError("missing permission declaration for HTTPS")
            if op == "https.get" and "body" in step:
                raise ValueError("GET does not take a body")
            for argument in SCRIPT_ARGUMENTS[op]:
                if argument == "target" and text(step, "target", 40) not in fields:
                    raise ValueError("script target must identify an input")
                if argument == "key":
                    key = text(step, "key", 80)
                    if not op.startswith("json.") and not LOCAL_KEY.fullmatch(key):
                        raise ValueError("invalid script data key")
                if argument == "path" and not valid_path(text(step, "path", 190), 190):
                    raise ValueError("invalid script asset path")
                if argument in {"value", "other", "index", "count", "url", "body"}:
                    value(step.get(argument), op, argument)
                if argument in {"skip", "steps"}:
                    skip = step.get(argument)
                    if type(skip) is not int or not 1 <= skip < len(steps) - index:
                        raise ValueError("script may only skip forward")
        for header, loop in enumerate(steps):
            if loop["op"] != "loop.repeat":
                continue
            last = header + loop["steps"]
            for line, step in enumerate(steps):
                inside = header < line <= last
                if inside and step["op"] == "loop.repeat":
                    raise ValueError("nested loops are not supported")
                if "skip" in SCRIPT_ARGUMENTS[step["op"]]:
                    dest = line + step["skip"] + 1
                    if (inside and dest > last + 1) or (not inside and header < dest <= last):
                        raise ValueError("invalid jump across loop boundary")
    return groups


BUTTONS = {'button', 'textButton', 'tonalButton', 'outlinedButton', 'elevatedButton', 'iconButton', 'imageButton', 'fab', 'extendedFab'}
ICONS = {'add', 'back', 'check', 'close', 'delete', 'edit', 'favorite', 'home', 'info', 'menu', 'more', 'next',
         'person', 'play', 'refresh', 'search', 'send', 'settings', 'share', 'star'}
GROUPS = {'row', 'column', 'flowRow', 'stack', 'gridLayout', 'surface', 'horizontalScroll', 'expandable',
          'bottomSheet', 'dialogPanel', 'pager', 'toolbar', 'bottomBar'}
PINNED = {'toolbar', 'bottomBar', 'fab', 'extendedFab'}
OPTION_CONTROLS = {'radio', 'dropdown', 'chips', 'segmented', 'tabs', 'multiChoice', 'autoComplete', 'spinner', 'popupMenu'}
RANGE_CONTROLS = {'slider', 'rating', 'stepper', 'numberPicker', 'rangeSlider', 'seekBar'}
TOGGLES = {'switch', 'checkbox', 'toggleButton'}
DATE_CONTROLS = {'date', 'datePicker', 'calendar'}
TIME_CONTROLS = {'time', 'timePicker'}
CONTROLS = OPTION_CONTROLS | RANGE_CONTROLS | TOGGLES | DATE_CONTROLS | TIME_CONTROLS | {'search', 'colorPicker'}
DISPLAY_ACTIONS = {'assistChip', 'listItem', 'topAppBar', 'banner'}
DISPLAY_CONTENT = {'circularProgress', 'table', 'barChart', 'lineChart', 'pieChart', 'carousel',
                   'tooltip', 'toast', 'snackbar', 'marquee', 'selectableText'}
DISPLAY = DISPLAY_ACTIONS | DISPLAY_CONTENT | {'badge', 'avatar', 'icon', 'loading', 'skeleton',
                                               'analogClock', 'digitalClock', 'chronometer'}
MEDIA = {'video', 'audio', 'drawingPad', 'htmlText'}
WIDGETS = (BUTTONS | GROUPS | CONTROLS | DISPLAY | MEDIA |
           {'heading', 'text', 'image', 'input', 'progress', 'divider', 'markdown', 'card', 'list', 'grid',
            'dialog', 'spacer', 'verticalDivider'})


def integer_in(record, key, low, high, default):
    value = record.get(key, default)
    if type(value) is not int or not low <= value <= high:
        raise ValueError(f'{key} must be an integer in {low}..{high}')
    return value


def validate_style(style):
    limits = {'width': (1, 2048), 'height': (1, 2048), 'weight': (1, 100), 'padding': (0, 96), 'radius': (0, 128),
              'borderWidth': (1, 16), 'elevation': (0, 24), 'fontSize': (8, 96)}
    if not isinstance(style, dict):
        raise ValueError('style must be an object')
    for key in style:
        if key in limits:
            integer_in(style, key, *limits[key], None)
        elif key in {'background', 'color', 'border'}:
            if not re.fullmatch(r'#(?:[0-9a-fA-F]{2})?[0-9a-fA-F]{6}', text(style, key, 9)):
                raise ValueError(f'invalid {key} color')
        elif key in {'fill', 'bold', 'italic'}:
            if type(style[key]) is not bool:
                raise ValueError(f'invalid {key} flag')
        elif key == 'align':
            if text(style, key, 40) not in {'start', 'center', 'end'}:
                raise ValueError('invalid alignment')
        elif key in {'visibleWhen', 'enabledWhen', 'equals'}:
            text(style, key, 240 if key == 'equals' else 40)
        else:
            raise ValueError(f'unknown style property: {key}')
    if 'width' in style and ('weight' in style or style.get('fill')):
        raise ValueError('width conflicts with weight/fill')
    if 'equals' in style and not {'visibleWhen', 'enabledWhen'}.intersection(style):
        raise ValueError('equals requires a condition')


def walk_widgets(widgets, pages):
    slots = set()
    flat = []

    def visit(widget, depth, root, parent=None):
        if depth > 6 or len(flat) - root >= 256:
            raise ValueError('a subtree is limited to 6 container levels and 256 widgets')
        kind = text(widget, 'type', 32)
        if kind not in WIDGETS:
            raise ValueError(f'unknown widget type: {kind}')
        if depth and ('page' in widget or kind in PINNED):
            raise ValueError('pages, toolbars, bottom bars and floating buttons must be top-level')
        page = text(widget, 'page', 40) if 'page' in widget else None
        if page is not None and page not in pages:
            raise ValueError('unknown page')
        if kind in PINNED:
            key = 'fab' if kind == 'extendedFab' else kind
            for p in ({page} if page is not None else pages or {''}):
                if (key, p) in slots:
                    raise ValueError(f'duplicate pinned {key} on page {p}')
                slots.add((key, p))
        if 'style' in widget:
            validate_style(widget['style'])
        flat.append(widget)
        if kind == 'card' or kind in GROUPS:
            if kind == 'card' and parent == 'card':
                raise ValueError('card cannot directly contain another card')
            if 'label' in widget or kind in {'card', 'expandable', 'bottomSheet', 'dialogPanel'}:
                localized_text(widget, 'label', 240)
            if kind != 'card':
                integer_in(widget, 'gap', 0, 64, 8)
                integer_in(widget, 'columns', 1, 6, 2)
            children = records(widget, 'widgets', 16 if kind == 'card' else 32)
            if not children:
                raise ValueError('expected at least one child')
            for child in children:
                visit(child, depth + 1, root, kind)
        elif 'widgets' in widget:
            raise ValueError('only containers accept widgets')
    for item in widgets:
        visit(item, 0, len(flat))
    return flat


def validate_control(widget, kind, options, low, high):
    from datetime import date
    if 'initial' not in widget:
        return
    raw = text(widget, 'initial', 8192 if kind in {'multiChoice', 'search', 'autoComplete'} else 80)
    if kind in OPTION_CONTROLS - {'autoComplete', 'multiChoice'} and raw not in options:
        raise ValueError('unknown initial option')
    if kind == 'multiChoice':
        try:
            selected = json.loads(raw)
        except RecursionError as exc:
            raise ValueError('invalid multiChoice JSON') from exc
        if not isinstance(selected, list) or len(selected) > 32 or any(not isinstance(s, str) for s in selected):
            raise ValueError('invalid multiChoice list')
        order = [text(item, 'value', 80) for item in widget['options']]
        if json.dumps([v for v in order if v in selected], ensure_ascii=False, separators=(',', ':')) != raw:
            raise ValueError('expected compact unique values in option order')
    if kind in TOGGLES and raw not in {'true', 'false'}:
        raise ValueError('expected true or false as a string')
    if kind in RANGE_CONTROLS:
        parts = raw.split(',')
        if (len(parts) != (2 if kind == 'rangeSlider' else 1) or
                any(not re.fullmatch(r'0|-?[1-9][0-9]*', s) or not low <= int(s) <= high for s in parts) or
                int(parts[0]) > int(parts[-1])):
            raise ValueError('invalid initial bounds')
    if kind == 'colorPicker' and not re.fullmatch('#[0-9A-F]{6}', raw):
        raise ValueError('expected uppercase #RRGGBB')
    if kind in DATE_CONTROLS and (not re.fullmatch(r'[0-9]{4}-[0-9]{2}-[0-9]{2}', raw)
                                  or not 1900 <= date.fromisoformat(raw).year <= 2100):
        raise ValueError('invalid initial date')
    if kind in TIME_CONTROLS and not re.fullmatch(r'(?:[01][0-9]|2[0-3]):[0-5][0-9]', raw):
        raise ValueError('invalid initial time')


def validate_layout(path, permissions, entries):
    layout = read_json(path)
    widgets = layout.get("widgets") if isinstance(layout, dict) else None
    if not isinstance(widgets, list):
        raise ValueError("layout must contain a widgets array")
    if not all(isinstance(widget, dict) for widget in widgets):
        raise ValueError("each widget must be an object")

    def multiline(widget, key, limit):
        for value in localized_values(widget.get(key)):
            text({key: re.sub(r"[\r\n\t]", " ", value)}, key, limit)

    def identifier(widget):
        key = text(widget, "id", 40)
        if not re.fullmatch(r"[a-zA-Z][a-zA-Z0-9_]{0,39}", key):
            raise ValueError("invalid input or page ID")
        return key

    def choices(widget, pages=False):
        items = records(widget, "pages" if pages else "options", 5 if pages else 32)
        values = set()
        for item in items:
            localized_text(item, "label", 40 if pages else 120)
            values.add(identifier(item) if pages else text(item, "value", 80))
        if not items or len(values) != len(items):
            raise ValueError("expected nonempty, unique pages or options")
        return values

    pages = choices(layout, pages=True) if "pages" in layout else set()
    bottom = layout.get('bottomNavigation', False)
    mode = text(layout, 'navigation', 16) if 'navigation' in layout else 'bottom' if bottom else 'none'
    if (type(bottom) is not bool or mode not in {'none', 'bottom', 'tabs', 'drawer', 'rail', 'auto'} or
            (bottom and mode != 'bottom') or (mode != 'none' and len(pages) < 2)):
        raise ValueError('invalid navigation mode or page count')
    flat = walk_widgets(widgets, pages)
    fields = {}
    for widget in flat:
        kind = text(widget, 'type', 32)
        if kind in {'heading', 'text'}:
            if ('source' in widget) == ('text' in widget):
                raise ValueError('text requires exactly one of source or text')
            if 'text' in widget:
                localized_text(widget, 'text')
        elif kind in {'spacer', 'verticalDivider'}:
            integer_in(widget, 'size', 1, 512, 12)
        elif kind not in GROUPS | {'card', 'divider', 'markdown'}:
            localized_text(widget, 'label', None if kind in {'button', 'image', 'input'} else 240)
        if kind in DISPLAY | {'markdown', 'htmlText'}:
            if (('source' in widget and 'text' in widget) or
                    (kind in DISPLAY_CONTENT | {'markdown', 'htmlText'} and not {'text', 'source'}.intersection(widget))):
                raise ValueError('invalid text/source')
            if 'text' in widget:
                multiline(widget, 'text', 8192)
        if kind in DISPLAY:
            if kind not in DISPLAY_ACTIONS and 'script' in widget:
                raise ValueError('display widget does not support script')
            if kind != 'circularProgress' and {'min', 'max'}.intersection(widget):
                raise ValueError('unexpected display range')
        if kind in {'image', 'imageButton', 'audio', 'video'} and not valid_path(text(widget, 'path', 190), 190):
            raise ValueError('invalid asset path')
        if kind in BUTTONS and 'icon' in widget and text(widget, 'icon', 24) not in ICONS:
            raise ValueError('unknown action icon')
        if kind == 'dialog':
            multiline(widget, 'text', 2048)
        if kind == 'grid':
            integer_in(widget, 'columns', 2, 4, 2)
        low, high = 0, 100
        if kind in RANGE_CONTROLS | {'progress', 'circularProgress'}:
            low = integer_in(widget, 'min', -1_000_000, 999_999, 0)
            high = integer_in(widget, 'max', low + 1, 1_000_000, 5 if kind == 'rating' else 100)
            if kind == 'rating' and (low != 0 or high > 10):
                raise ValueError('rating requires min=0 and max=1..10')
            if kind == 'numberPicker' and high - low > 10_000:
                raise ValueError('numberPicker range too large')
        if kind in CONTROLS | {'input'}:
            if 'storageKey' in widget:
                text(widget, 'storageKey', 80)
            key = identifier(widget)
            if key in fields:
                raise ValueError('duplicate field ID')
            fields[key] = widget
        if kind == 'input':
            lines = integer_in(widget, 'lines', 1, 2_147_483_647, 1)
            if 'initial' in widget:
                multiline(widget, 'initial', 8192)
            for key in ('placeholder', 'supportingText'):
                if key in widget:
                    localized_text(widget, key, 240)
            for key in ('readOnly', 'filled'):
                if key in widget and type(widget[key]) is not bool:
                    raise ValueError('input flags must be boolean')
            keyboard = text(widget, 'inputType', 16) if 'inputType' in widget else 'text'
            if (keyboard not in {'text', 'number', 'phone', 'email', 'decimal', 'password', 'pin', 'uri'} or
                    (lines > 1 and (keyboard != 'text' or 'onSubmit' in widget))):
                raise ValueError('invalid inputType/onSubmit')
        if kind in CONTROLS:
            validate_control(widget, kind, choices(widget) if kind in OPTION_CONTROLS else set(), low, high)
    script_path = text(layout, 'scripts', 200, optional=True)
    scripts = validate_scripts(entries[script_path], fields, permissions) if script_path in entries else {}
    if 'scripts' in layout and not scripts:
        raise ValueError('layout scripts must identify a packaged script file')
    if 'onRefresh' in layout and text(layout, 'onRefresh', 80) not in scripts:
        raise ValueError('unknown refresh script')
    for widget in flat:
        kind = text(widget, 'type', 32)
        style = widget.get('style', {})
        for condition in ('visibleWhen', 'enabledWhen'):
            if condition in style and text(style, condition, 40) not in fields:
                raise ValueError('unknown condition field')
        if kind in CONTROLS | {'list', 'grid'} and 'onChange' in widget and text(widget, 'onChange', 80) not in scripts:
            raise ValueError('unknown onChange script')
        if kind == 'input' and 'onSubmit' in widget and text(widget, 'onSubmit', 80) not in scripts:
            raise ValueError('unknown input script')
        if kind in DISPLAY_ACTIONS | {'dialog'} and 'script' in widget and text(widget, 'script', 80) not in scripts:
            raise ValueError('unknown script')
        if kind in {'list', 'grid', 'progress'} or (kind in DISPLAY | {'markdown', 'htmlText', 'heading', 'text'} and 'source' in widget):
            source = text(widget, 'source', 40)
            if source not in fields:
                raise ValueError('missing source field')
            if kind in {'list', 'grid'}:
                target = text(widget, 'target', 40)
                if target not in fields or target == source:
                    raise ValueError('invalid selection target')
        if kind not in BUTTONS:
            continue
        action = text(widget, "action", 48)
        if action == "page.open":
            if text(widget, "target", 40) not in pages:
                raise ValueError("unknown destination page")
            continue
        if action == "notifications.show":
            localized_text(widget, "text", 240)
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


def openssl(*args, data=None):
    try:
        return subprocess.run(["openssl", *args], input=data, stdout=subprocess.PIPE, check=True).stdout
    except subprocess.CalledProcessError as exc:
        raise ValueError("OpenSSL signing failed; use a 2048–4096 bit RSA key") from exc


def signed_manifest(entries, key):
    manifest = read_json(entries["manifest.json"], bounded=True)
    text(manifest, "author", 100)
    public = openssl("rsa", "-in", str(key), "-pubout", "-outform", "DER")
    description = openssl("pkey", "-pubin", "-inform", "DER", "-text", "-noout", data=public)
    bits = re.search(rb"\((\d+) bit\)", description)
    if not bits or not 2048 <= int(bits[1]) <= 4096:
        raise ValueError("expected a 2048–4096 bit RSA key")
    manifest["signingKey"] = base64.b64encode(public).decode("ascii")
    encoded = json.dumps(manifest, ensure_ascii=False, separators=(",", ":")).encode()
    if len(encoded) > MANIFEST_LIMIT:
        raise ValueError("signed manifest exceeds 1 MiB")
    return encoded


def pack(source, output, sign_key=None):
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
    if sign_key is not None:
        sign_key = Path(sign_key).resolve()
        if sign_key.is_relative_to(source) or sign_key == output:
            raise ValueError("keep the private key outside the package and separate from its output")
        manifest = signed_manifest(entries, sign_key)
        total += len(manifest) - entries["manifest.json"].stat().st_size
        if total + 1024 > EXTRACT_LIMIT or len(entries) >= PACKAGE_ENTRY_LIMIT:
            raise ValueError("no room for the signature")
    with tempfile.NamedTemporaryFile(dir=output.parent, delete=False) as temporary:
        temporary_path = Path(temporary.name)
    try:
        with zipfile.ZipFile(temporary_path, "w") as archive:
            payload = bytearray(b"IntegApp-v1\n")
            for name, item in sorted(entries.items()):
                info = zipfile.ZipInfo(name)
                info.compress_type = zipfile.ZIP_DEFLATED
                with archive.open(info, "w") as compressed:
                    if sign_key is None:
                        with item.open("rb") as source_file:
                            shutil.copyfileobj(source_file, compressed, 64 * 1024)
                        continue
                    digest = hashlib.sha256()
                    if name == "manifest.json":
                        digest.update(manifest)
                        compressed.write(manifest)
                    else:
                        with item.open("rb") as source_file:
                            while block := source_file.read(64 * 1024):
                                digest.update(block)
                                compressed.write(block)
                    payload.extend(f"{digest.hexdigest()}  {name}\n".encode("ascii"))
            if sign_key is not None:
                signature = openssl("dgst", "-sha256", "-sign", str(sign_key), data=payload)
                archive.writestr(zipfile.ZipInfo(SIGNATURE_PATH), base64.b64encode(signature))
        if temporary_path.stat().st_size > PACKAGE_LIMIT:
            raise ValueError(f"compressed package is larger than {PACKAGE_LIMIT // GIB} GiB")
        temporary_path.replace(output)
    finally:
        temporary_path.unlink(missing_ok=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--sign-key", type=Path, help="author RSA PEM private key outside the source tree (requires OpenSSL)")
    args = parser.parse_args()
    try:
        pack(args.source, args.output, args.sign_key)
    except (OSError, ValueError) as error:
        sys.exit(f"pack: {error}")
    print(args.output)
