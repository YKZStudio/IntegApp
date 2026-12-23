# Display, data and feedback widgets · Format 2

[简体中文](DISPLAY-ZH.md) · [Fields and translations](WIDGETS.md) · [Scripts](SCRIPTS.md)

## Try a live chart

Use this as the layout of a native app. Edit the numbers in **Orders** to update both charts, tap a point or a legend entry, then drag the **Goal** slider. No network, extra files, scripts or permissions are needed.

```json
{
  "widgets": [
    {"type":"topAppBar","label":{"default":"Weekly review","zh":"每周回顾"},"text":"Week 12"},
    {"type":"input","label":"Orders","id":"orders","lines":3,"initial":"Mon:12\nTue:20\nWed:15"},
    {"type":"barChart","label":"Daily orders","source":"orders"},
    {"type":"pieChart","label":"Share","source":"orders"},
    {"type":"slider","id":"goal","label":"Goal","initial":"65"},
    {"type":"circularProgress","label":"Completion","source":"goal"},
    {"type":"table","label":"Revenue","text":"City|Sales|Costs\nParis|120|80\nTokyo|100|70"},
    {"type":"carousel","label":"Next steps","text":"Review costs\nSet a new target\nShare the report"},
    {"type":"snackbar","label":"Hint","text":"Change Orders to update both charts."}
  ]
}
```

## Shared fields

All 23 types below require `label` (up to 240 UTF-16 units). Use **either** localized multiline `text` (up to 8,192 units) **or** `source` (an existing field ID), never both. `label` and `text` accept strings or translation maps with `default`. `source` reads the current field value, even when the field appears later in the layout. These widgets do not write fields.

- **Content required:** `circularProgress`, `table`, `barChart`, `lineChart`, `pieChart`, `carousel`, `marquee`, `selectableText`, `toast`, `snackbar`, `tooltip`.
- **Content optional:** all other types below. Only `assistChip`, `banner`, `listItem` and `topAppBar` accept a `script` ID. Without it they have no button action. With it, pressing the whole item runs the script once; a field update never triggers the action.
- Only `circularProgress` accepts `min` and `max`. Per-widget positions, selection and stopwatch state are local UI state, not storage keys.

## Data formats

| Type | Content and interaction |
| --- | --- |
| `table` | First nonblank line = header. Separate cells with pipes (\|), or tabs if the header has no pipes. Do not include Markdown separator lines or leading/trailing pipes unless you want blank columns. Trim each cell; skip blank lines. Read up to 8 header columns and 100 body rows. Pad short rows with blanks and ignore extra cells. Scroll horizontally, scroll the body independently or tap a row to expand/collapse it. |
| `barChart`, `lineChart` | One `name:value` per line, e.g. `Morning:-3\nNoon:8.5\nNight:2`. The last `:` or `：` separates the label from a finite number; use a dot for decimals. The vertical scale includes zero. |
| `pieChart` | Same line format; skip negative numbers. At least one positive value is needed. Shows a ring with the selected share. |
| `carousel` | Up to 100 nonblank trimmed lines, or a flat JSON array encoded as a string, e.g. `"[\"A\",\"B\"]"`. Same items as `list`: strings, numbers and booleans. Swipe or use the previous/next buttons. There is no autoplay. |
| `circularProgress` | Numeric text such as `"65"`, not `"65%"`. Integer bounds default to 0 and 100; −1,000,000 ≤ `min` < `max` ≤ 1,000,000. Values clamp to the range; invalid or non-finite input means 0% progress. |

Charts use the first 24 valid entries in input order, skipping malformed lines. The chart and its horizontally scrollable text legend select the same entry. Each legend item includes its original number so the chart can be explored without relying on color or precise gestures. For example, `08:30:12\n09:00:16` labels the points `08:30` and `09:00`.

## Labels, status and time

| Type | Behavior |
| --- | --- |
| `badge` | A small pill with the content next to the label. With no content, the label itself is the badge. |
| `avatar` | A monogram from the first character of the content, otherwise the label. |
| `icon` | Built-in symbol: `star`, `favorite`, `warning`, `check`, `home`, `person`, `settings`, `search`, `notifications`, `lock` or `info` (fallback). Use a descriptive label for assistive technology. |
| `assistChip`, `banner`, `listItem`, `topAppBar` | Compact chip, highlighted note, list row or **inline** title bar. Optional content is supporting text. Add e.g. `"script":"refresh"` only if `refresh` exists in the layout's script file. |
| `loading`, `skeleton` | Descriptive loading status or placeholder. The arc turns twice at most and the skeleton is static. These do not start a task or detect its completion. |
| `analogClock`, `digitalClock` | Device-local time in the system's 12/24-hour format. The dial also has a text readout. Updates on minute and system time changes while active. Optional content is a caption. |
| `chronometer` | Stopwatch with Start/Pause/Resume and Reset. Uses elapsed time, not the wall clock. No ticking before Start. A running timer includes time away from the screen without requiring a background job. Optional content is a caption. |

## Feedback and text

| Type | Behavior |
| --- | --- |
| `toast`, `snackbar`, `tooltip` | Tap the labeled button for an Android toast, an inline dismissible snackbar or an anchored tooltip. A tooltip also supports long press. Editing a source never automatically pops up a message. These short previews use one line of input text (up to 240 units); Android may display less. |
| `marquee` | Scroll a single-line preview of up to 120 units once if it overflows. Expand for the full, selectable text or collapse again. |
| `selectableText` | Plain text with native selection and user-initiated copying. Long content scrolls within the widget. |

Text is never treated as an external image, executable code or a URL to fetch. Provide compact captions and use `selectableText` for longer passages.
