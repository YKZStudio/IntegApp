# Native widgets and translations · 0.4.2

[简体中文](WIDGETS-ZH.md) · [Package format](PACKAGE-FORMAT.md) · [Pocket garden source](../examples/showcase/)

Full index: [Layouts and styling](LAYOUT.md) · [Controls](CONTROLS.md) · [Display and charts](DISPLAY.md) · [Media and drawing](MEDIA.md). The base widgets follow.

## Try it

```sh
python3 tools/pack.py examples/showcase garden.integapp
```

Import the archive into IntegApp. Switch **Indoor pot** on: its script selects **Partial shade**. Drag the water slider, save the level, then choose a day and time. Open **Seeds**, add a plant, tap its tile, then open **Notes** to edit the generated heading and see the Markdown preview. Cancel **Clear seeds** to keep the list, or confirm to store an empty array. No permissions, network access or external libraries are needed.

## Text and locale

Format 2 still accepts plain strings and an empty `widgets` array. Display strings can instead be translations, e.g. `{"default":"Garden","zh":"花园","zh-CN":"我的花园"}`. This works for manifest `name`, `description`, `changelog`, widget text and labels (including images, notifications, options and pages), initial input text and script literal values. IDs, action names, storage keys, option values, file paths and control values are **not** translated.

The Runner uses the host language override, otherwise the system locale. It tries the full tag, then strips extensions and variants, tries language + script, language + region, language alone, and finally `default`. Thus `zh-Hans-CN` can match `zh-CN`. The exact key `default` is required. Up to 64 string entries including `default`; other keys match `[A-Za-z]{2,8}(?:-[A-Za-z0-9]{1,8})*` (63 characters maximum), case-insensitive, no duplicates. Every translation must pass that field's validation. Existing saved content is data, not retranslated text.

## Fields, events and storage

All interactive fields share one string map across pages and cards. Supply `id` matching `[A-Za-z][A-Za-z0-9_]{0,39}` and a `label`. IDs are unique across the layout. `initial` and `storageKey` are optional. Unsaved drafts on recreation take precedence over a stored string, then `initial`, then the widget default. `storage.save` and `storage.load` still require `storageKey`; editing alone does not save to disk. Controls can also be targets of `field.set`, sources via `{"field":"id"}` and targets of existing field buttons.

| `type` | Parameters and string representation |
| --- | --- |
| `input` | As before, optional positive `lines`; optional localized `initial` up to 8,192 UTF-16 units. |
| `switch`, `checkbox` | `"true"` or `"false"` (default). |
| `radio`, `dropdown` | `options`: 1–32 objects such as `{"value":"sun","label":"Full sun"}`. Unique nonblank values up to 80 units and labels up to 120. Initially the first value unless `initial` selects another. |
| `slider` | Integer `min` / `max` (defaults 0 / 100), −1,000,000 ≤ min < max ≤ 1,000,000. `initial` is an integer **string**, defaulting to min. |
| `date`, `time` | Android pickers. Initially empty, or `initial` in `YYYY-MM-DD` (1900–2100) / `HH:mm` (24-hour) form. |

On the new controls an optional `onChange` names a script in the root `scripts` file. User changes update the field **before** running the script; sliders run it on release. Script and storage writes never fire a second event. Invalid typed values fall back to the initial value; out-of-range slider integers are clamped. Existing 8,192-unit input limits still apply.

## Display and selection

| `type` | Behavior |
| --- | --- |
| `progress` | `label`, `source` field ID and the same range as a slider. Shows a clamped percentage; invalid input shows zero progress. |
| `divider` | Horizontal separator. |
| `card` | `label` and `widgets` containing 1–16 non-card children. Children inherit the page. A module still addresses the original **one-based top-level** widget positions, including hidden or off-page elements. |
| `list`, `grid` | `label`, `source`, distinct `target`, optional `onChange`. Read the first 100 nonblank trimmed lines or entries from a flat JSON array of strings, numbers and booleans. Tap to write the selected text to `target` and run the script. Grid `columns`: 2–4, default 2. |
| `dialog` | `label`, multiline `text` (up to 2,048 units) and optional `script`. Only confirmation runs it. |
| `markdown` | Exactly one of localized multiline `text` or `source` field ID. Up to 8,192 units. Supports `#` through `###` headings, `-` or `*` bullets, bold, italic and inline code. HTML and links stay inert; no remote content. |

New widget labels allow 240 UTF-16 units. String fields reject blank text, controls and bidi overrides; multiline fields also allow LF, CR and tab. Script literals follow the script rules.

## Pages

```json
{
  "pages": [{"id":"one","label":"Start"},{"id":"two","label":"Details"}],
  "bottomNavigation": true,
  "widgets": [
    {"type":"heading","text":"Garden"},
    {"type":"button","page":"one","label":"Details","action":"page.open","target":"two"},
    {"type":"markdown","page":"two","text":"## Plan\n- **Water** at dawn"}
  ]
}
```

`pages` is optional: 1–5 unique IDs (same syntax as field IDs), labels up to 40 units. The first page opens initially. Omit `page` on a widget to show it on every page. Set `bottomNavigation` to `true` for a fixed bar with at least two pages, or use `page.open` buttons alone. Back returns to the previous page; revisiting a page pops back to it. Missing pages, fields, permissions and script references are rejected even in card children and on other pages.
