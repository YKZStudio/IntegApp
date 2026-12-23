# Integrated app package format

[简体中文](PACKAGE-FORMAT-ZH.md)

**0.4.2 extensions (still format 2):** [Updates, signatures and migrations](UPDATES.md) · [Localization, widgets and pages](WIDGETS.md) · [JSON, arrays, loops and HTTPS](SCRIPTS.md) · [Catalogs and modules](CATALOG.md). The compatible base format follows.

An `.integapp` package is a ZIP archive with a root `manifest.json`, a JSON layout, and an optional PNG icon. Convert older HTML entry points to a format 2 layout.

```json
{
  "format": 2,
  "id": "com.example.notes",
  "name": "Notes",
  "version": "1.0.0",
  "entry": "layout.json",
  "permissions": ["fileRead"]
}
```

```json
{
  "widgets": [
    {"type": "heading", "text": "Notes"},
    {"type": "input", "id": "note", "label": "Note", "lines": 4, "storageKey": "note"},
    {"type": "button", "label": "Save locally", "action": "storage.save", "target": "note"},
    {"type": "button", "label": "Open text file", "action": "file.read", "target": "note"}
  ]
}
```

| Widget | Fields |
| --- | --- |
| `heading`, `text` | `text` |
| `image` | Resource `path` and accessible `label` |
| `input` | Unique `id`, `label`, optional positive integer `lines` (defaults to 1), optional `storageKey` |
| `button` | `label`, `action`, and any arguments below |

| Action | Permission | Arguments and behavior |
| --- | --- | --- |
| `root.info` | `root` | Read the authorized root UID |
| `graphics.benchmark` | — | Compatibility action for older 3D packages |
| `script.run` | — | `script` names a script declared in the layout |
| `storage.save`, `storage.load` | — | `target` names an input with a `storageKey` |
| `clipboard.copy` | `clipboard` | `target` names an input |
| `notifications.show` | `notifications` | `text` is the notification body |
| `camera.preview` | `camera` | Show a camera thumbnail |
| `file.read`, `file.write` | `fileRead`, `fileWrite` | `target` names an input |
| `shizuku.info` | `shizuku` | Read service API version and UID |
| `dhizuku.info` | `dhizuku` | Read service API version and device owner package |

The layout may contain an empty `widgets` array. Widgets render as they enter the viewport, images decode on demand, and tall inputs scroll internally. IntegApp 3.2.0 removes the former per-layout size, component, text, and label limits.

The common packaging limits are 2 GiB compressed, 4 GiB unpacked, and 16,384 ZIP entries. The manifest is limited to 1 MiB. Regular JSON, PNG, and TXT files are limited to 8 MiB each. Each resource under `data/` is limited to 1 GiB. Icons must fit within 512 × 512 pixels, and layout pictures are sampled to a maximum side of about 1,024 pixels for display.

Use Python 3.10 or later to package an app.

```sh
python3 tools/pack.py path/to/project output.integapp
```

## License, options, and installation downloads

Add these optional fields to `manifest.json`. The sample size and digest correspond to the five UTF-8 bytes in `hello`. Replace the URL, size, and digest when using a different resource.

```json
{
  "license": {"title": "License agreement", "file": "license.txt"},
  "options": [{"id": "extras", "label": "Extra dictionary", "default": false}],
  "downloads": [{
    "path": "dictionary.txt",
    "url": "https://example.com/dictionary.txt",
    "bytes": 5,
    "sha256": "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
    "option": "extras"
  }]
}
```

A license is a packaged UTF-8 TXT file up to 64 KiB. Each download specifies an HTTPS URL, relative resource path, exact byte count, and SHA-256 digest. Omit `option` to make the download required. A package can declare up to 64 options and 256 downloads totaling up to 16 GiB. IntegApp checks free space before extraction and before downloading selected assets. Layout images and scripts can access installed downloads and packaged `data/` assets by the same relative path.

## Declarative scripts

Add `"scripts": "logic.json"` to the layout root. A button can reference a script with `{"type":"button","label":"Save","action":"script.run","script":"save"}`. The script file can contain:

```json
{
  "scripts": {
    "save": [
      {"op":"data.put","key":"note","value":{"field":"note"}},
      {"op":"status","value":"Saved"}
    ]
  }
}
```

| Operation | Behavior |
| --- | --- |
| `field.set` | Write `value` to the `target` input |
| `data.get` | Read `key` into `target` |
| `data.put` | Persist `value` with `key` |
| `data.remove` | Remove `key` |
| `asset.text` | Read up to 32 KiB of UTF-8 from `path` into `target` |
| `option.get` | Write the installation option `key` to `target` as `true`, `false`, or an empty string |
| `status` | Show `value` |
| `if.equal` | If `value` and `other` differ, skip forward by `skip` steps |
| `text.trim`, `text.upper`, `text.lower` | Trim surrounding whitespace or change case using locale-independent rules; write `value` transformed into `target` |
| `text.length` | Write the Unicode code point count of `value` to `target` (not bytes or grapheme clusters) |
| `text.concat` | Write `value` followed by `other` to `target` |
| `math.add`, `math.subtract`, `math.multiply`, `math.divide` | Compute `value` +, −, × or ÷ `other` and write the result to `target` |
| `if.blank` | Continue if `value` is empty or whitespace only; otherwise skip `skip` steps |
| `if.contains` | Continue if `value` contains `other` (case sensitive); otherwise skip `skip` steps |
| `if.greater`, `if.less` | Continue if `value` is numerically greater/less than `other`; otherwise skip `skip` steps |

The text, math and four additional conditions require IntegApp 0.4+, still using format 2. `skip` must be a positive integer no greater than the number of remaining instructions. Inputs and text literals are limited to 8,192 UTF-16 units. Generated text is truncated without splitting a surrogate pair. Numeric operands are plain decimal strings (optional sign, ASCII digits, decimal point, no exponent), with up to 128 characters after stripping spaces, tabs and line breaks. Results are limited to 128 characters; division rounds half-up to 12 decimal places. Invalid numbers, division by zero or overflow abort the script without committing changes. See the [Counter example](../examples/starters/en/counter/logic.json) for a runnable example.

Use a string, a language map or a field reference such as `{"field":"note"}` for `value` and `other`. A layout can declare up to 48 scripts, each with up to 64 source steps. See the [0.4.2 script reference](SCRIPTS.md) for extra operations and execution limits. Oversized JSON and HTTPS results fail rather than truncate. Scripts and storage buttons share the app's private key-value store, which allows up to 512 entries and 4 MiB. Script writes commit when the script completes successfully. See the [debugging guide](DEBUGGING.md#app-debugging-policy) for the manifest's `debuggable` field.
