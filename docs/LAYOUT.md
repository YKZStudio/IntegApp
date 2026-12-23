# IntegApp 0.4.2 · Native layouts

[简体中文](LAYOUT-ZH.md) · [Basics and localization](WIDGETS.md) · [Controls](CONTROLS.md) · [Display and charts](DISPLAY.md) · [Media and drawing](MEDIA.md) · [Debugging](DEBUGGING.md)

Format 2 supports 87 widget types rendered by Android Views and Jetpack Compose. This is a declarative UI, not a loader for APKs, custom View classes, third-party SDKs or system services. Existing permission checks apply to all actions, including those inside hidden containers.

```sh
python3 tools/pack.py examples/trailbook Trailbook.integapp
python3 tools/pack.py examples/quiet Quiet.integapp
```

[Trailbook](../examples/trailbook/layout.json) uses all 87 types. Toggle the route, confirm a plan, edit chart values, save a journal entry and reopen it. Art, audio and video are local. With interactive debugging on, press the floating `debug` button (green by default), enter `scripts` and `run refresh`, then tap again to collapse. [Quiet](../examples/quiet/manifest.json) opts out of debugging: the same button is disabled (red by default). Both buttons disappear when the global switch is off.

## Interactive layout

```json
{
  "widgets": [
    {"type":"column","gap":12,"style":{"background":"#16493F","padding":16,"radius":18,"fill":true},"widgets":[
      {"type":"text","text":"TRAIL 01","style":{"fontSize":14,"color":"#BCE7D2","bold":true}},
      {"type":"heading","source":"name","style":{"color":"#FFFFFF"}}
    ]},
    {"type":"input","label":"Title","id":"name","initial":"Along the creek","placeholder":"Enter title","storageKey":"title"},
    {"type":"checkbox","id":"ready","label":"Allow saving"},
    {"type":"row","widgets":[
      {"type":"tonalButton","label":"Save","action":"storage.save","target":"name","icon":"check","style":{"enabledWhen":"ready","weight":2}},
      {"type":"textButton","label":"Read","action":"storage.load","target":"name"}
    ]}
  ]
}
```

Use either `text` or a `source` field reference on `text` and `heading`. References can point forward and across pages. Hidden fields retain their values. Modules still address the original top-level widget order.

## Group types

| Type | Behavior |
|---|---|
| `column`, `row`, `flowRow` | Vertical stack, horizontal weighted row, wrapping row. Fixed widths take space first; remaining row children share it equally by default. |
| `horizontalScroll`, `gridLayout` | Horizontal scrolling with up to 320 dp per child; static equal-width grid with `columns` 1–6 (default 2). Use `grid` for dynamic data instead. |
| `stack`, `surface` | Overlay in array order (last on top), or a themed surface. Child `align` in a stack picks top-start, center or top-end. |
| `pager`, `expandable` | Swipe between children, or expand/collapse a section. The latter requires a `label`. |
| `bottomSheet`, `dialogPanel` | Open a sheet or dialog containing nested widgets with a required `label` button. |
| `toolbar`, `bottomBar` | Pinned action rows, at most one of each per page, including global widgets. |
| `spacer`, `verticalDivider` | Square space and vertical divider. `size` 1–512 dp, defaults 12 and 32 respectively. |

Each new container takes 1–32 children in `widgets`, optional `label` unless noted and `gap` 0–64 dp (default 8). A `card` still requires a label, 1–16 children and no direct card child. Each subtree has at most 256 nodes including the root, descending up to six levels. Top-level widgets remain streamed. Only top-level widgets can specify `page` or be pinned. Children inherit the page.

## Navigation and actions

- Root `navigation`: `none`, `bottom`, `tabs`, `drawer`, `rail` or `auto`. All but `none` need 2–5 pages. `auto` uses a rail from 600 dp of available width, a bottom bar below. Legacy `bottomNavigation:true` is compatible with `bottom` only. Set `onRefresh` to a declared script name to enable pull-to-refresh.
- `input` supports localized `placeholder` and `supportingText`, boolean `filled` and `readOnly`, and `inputType`: `text`, `number`, `decimal`, `phone`, `email`, `uri`, `password`, `pin`. Keyboard hints do not validate input. Masked input does not encrypt storage; do not use real secrets in demos. `onSubmit` runs a script on the single-line IME Done action. Multiline accepts only `text` without `onSubmit`.
- `button`, `outlinedButton`, `textButton`, `tonalButton`, `elevatedButton`, `iconButton`, `imageButton`, `fab`, `extendedFab` use the same [actions](PACKAGE-FORMAT.md) and `page.open`. Supply a `label` and, for image buttons, a `path` relative to `data/`. A page may have one floating button (`fab` or `extendedFab`) at the bottom end. Leave room with a trailing spacer.
- Optional button `icon`: `add`, `back`, `check`, `close`, `delete`, `edit`, `favorite`, `home`, `info`, `menu`, `more`, `next`, `person`, `play`, `refresh`, `search`, `send`, `settings`, `share`, `star`.

## Optional `style` object

- `width`, `height` 1–2048 dp; `weight` 1–100; `fill:true` uses available width. `width` conflicts with `weight` and `fill:true`.
- `padding` 0–96, `radius` 0–128, `elevation` 0–24 and `borderWidth` 1–16 dp. `background` and `border` use `#RRGGBB` or `#AARRGGBB`. This is an outer wrapper; platform controls keep their own theme.
- `align`: `start`, `center` or `end`. Use `fill:true` to center a short line in a full-width column. `color`, `fontSize` (8–96 sp), `bold` and `italic` customize text, headings, Markdown, editor bodies and button text.
- `visibleWhen` and `enabledWhen` point to fields compared with `equals` (default string `"true"`). Both share that comparison value when specified together. This is presentation logic, not a permission check.
