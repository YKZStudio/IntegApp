# Format 2 · Native controls

[简体中文](CONTROLS-ZH.md) · [Widgets, pages and translations](WIDGETS.md) · [Scripts](SCRIPTS.md)

A control is a field, not an action. Give it a `type`, a unique `id` matching `[A-Za-z][A-Za-z0-9_]{0,39}` and a `label` (up to 240 UTF-16 units). Use it on a page or inside a card. Labels may be localized; option values and field values stay the same in every language. All values, including numbers, booleans and arrays, are **strings**. Omit `initial` to get the default; an explicit empty or blank `initial` is invalid.

## A working example

Use this layout with the script file below. Select several days, move the two handles, and press **Save interval**. Reopening the app restores the saved fields. **Load interval** discards an unsaved interval edit.

```json
{
  "scripts": "logic.json",
  "widgets": [
    {"type":"multiChoice","id":"days","label":"Training days","storageKey":"days","onChange":"saveDays",
     "options":[{"value":"mon","label":{"default":"Monday","zh":"周一"}},{"value":"fri","label":"Friday"}],
     "initial":"[\"mon\"]"},
    {"type":"rangeSlider","id":"interval","label":"Minutes","min":5,"max":90,"initial":"15,45","storageKey":"minutes"},
    {"type":"button","label":"Save interval","action":"storage.save","target":"interval"},
    {"type":"button","label":"Load interval","action":"storage.load","target":"interval"},
    {"type":"timePicker","id":"start","label":"Start","initial":"09:30"},
    {"type":"colorPicker","id":"accent","label":"Team color","initial":"#1463FF"}
  ]
}
```

`logic.json`:

```json
{
  "scripts": {
    "saveDays": [
      {"op":"data.put","key":"days","value":{"field":"days"}},
      {"op":"status","value":{"field":"days"}}
    ]
  }
}
```

## Choosing values

Supply `options` only where indicated. Each list has 1–32 objects like `{"value":"train","label":"By train"}`. Nonblank values must be unique (up to 80 units); labels allow 120. In the single-choice rows, the default is the **first value**. Set `initial` to a value, not a label or numeric index.

| `type` | Interaction | Value |
| --- | --- | --- |
| `switch`, `checkbox`, `toggleButton` | Switch, check box or a native latching button with on/off text. No `options`. | `"true"` or `"false"` (default). |
| `radio`, `dropdown` | Vertical radio buttons or a dropdown button. | One of `options`. |
| `chips`, `segmented`, `tabs` | Wrapping chips, a joined button strip or scrollable tabs. Tabs set the field; they do not navigate to another page. | One of `options`. |
| `spinner`, `popupMenu` | Android spinner or a button opening a checked native popup menu. | One of `options`. |
| `multiChoice` | Independently check any number of `options`. | Compact JSON array **inside a string**, in option order, no duplicates. Default `"[]"`. |
| `autoComplete` | Type freely or pick a suggestion from `options`. Matches label or value, ignoring case. Picking a label writes its value. | Single-line text, empty by default. |
| `search` | Type a query, submit with the magnifier or keyboard, or clear it. No `options`; implement the search in your script. | Single-line text, empty by default. |

For `multiChoice`, use `"initial":"[\"mon\",\"fri\"]"`, not a nested JSON array. Escape quotes and backslashes in the array, but do not escape `/` or non-ASCII characters. The field works directly with `array.length` and `array.get`. A runtime write with repeated or reordered values is normalized to option order; an unknown value or malformed array resets the field to its initial value.

## Numbers and ranges

`min` and `max` are JSON integers. Unless specified otherwise they default to `0` and `100`, with −1,000,000 ≤ `min` < `max` ≤ 1,000,000. `initial` is a decimal **string** in range, with no leading zeroes, plus sign or decimal point. It defaults to the minimum for a single value.

| `type` | Interaction and additional rules |
| --- | --- |
| `slider`, `seekBar` | Material slider or Android seek bar. |
| `stepper` | Minus and plus buttons change the value by one and stop at the bounds. |
| `numberPicker` | Native wheel, no wrapping. Negative values are allowed; `max - min` must be at most 10,000. |
| `rating` | Whole stars with a clear button. `min` must be 0 and `max` must be 1–10 (default 5). |
| `rangeSlider` | Two handles. Use `"low,high"` with no spaces and `min ≤ low ≤ high ≤ max`. Defaults to both bounds. |

## Dates, times and colors

| `type` | Interaction | Value and default |
| --- | --- | --- |
| `date`, `time` | Open the platform picker in a dialog. | Empty until chosen, unless initialized. |
| `calendar`, `datePicker` | Embedded month calendar or embedded date wheels. | Real date `YYYY-MM-DD`, years 1900–2100; local today by default. |
| `timePicker` | Embedded platform time picker using the device clock preference. | `HH:mm` (always 24-hour text); current local minute by default. |
| `colorPicker` | Adjust red, green and blue independently; see the swatch and exact code. | Uppercase `#RRGGBB`, default `#000000`; no alpha. |

Dialog values use the same date and time formats as embedded pickers. Only the dialog fields can be reset to empty text at runtime. Defaults for embedded pickers are resolved when the layout loads, not continuously while it is visible.

## Scripts, drafts and storage

- `onChange` names a script. The field is updated **before** the script runs. Sliders, color channels and seek bars commit on release. Text edits update the draft immediately; `search` and `autoComplete` run the script on submit, clear or suggestion selection, not on every keystroke. Other controls report user changes directly. Busy controls are disabled.
- Read a field with `{"field":"interval"}` or set one with `{"op":"field.set","target":"interval","value":"20,30"}`. Script writes, initial binding and storage loads do not trigger `onChange`.
- `storageKey` enables `storage.save` / `storage.load` buttons and initial loading. Editing alone does **not** save. An unsaved draft on recreation takes precedence over storage, then `initial`, then the default. The example uses `data.put` with the same key to save days on every change.
- Invalid runtime values fall back to the initial value. Valid integers outside the range are clamped; reversed ranges are invalid. Lowercase runtime RGB is uppercased. `search`, `autoComplete` and `multiChoice` allow up to 8,192 UTF-16 units for `initial`; other controls allow 80. Overlong editor input is rejected; loaded free text is bounded without splitting a surrogate pair, and control characters become spaces.
