# IntegApp 0.4.2 · 组件与原生布局

[English](LAYOUT.md) · [基础与多语言](WIDGETS-ZH.md) · [交互控件](CONTROLS-ZH.md) · [展示及图表](DISPLAY-ZH.md) · [音视频及绘画](MEDIA-ZH.md) · [动态调试](DEBUGGING-ZH.md)

格式 2 共支持 87 个 `type` 值。它们由 Android View 或 Jetpack Compose 原生渲染；这是声明式界面协议，不是任意 APK、第三方 SDK、自定义 View 类或 Android 系统服务的加载器。普通组件没有额外系统权限；按钮使用的操作仍受原权限和授权检查约束。

## 先跑示例

```sh
python3 tools/pack.py examples/trailbook Trailbook.integapp
python3 tools/pack.py examples/quiet Quiet.integapp
```

导入[山行手帐](../examples/trailbook/layout.json)可浏览全部 87 种组件。试着切换「显示路书」、勾选「已确认路线」、编辑统计页的数值、保存手帐并重开。音频、视频和图像来自包内数据，不需网络。开启动态调试时，点悬浮 `debug`（默认左下角绿色），输入 `scripts`、`run refresh`，再次点击即可收起。[静读](../examples/quiet/manifest.json)设置了 `debuggable: false`，开启动态调试只显示禁用按钮（默认红色）。关掉总开关两者都不显示按钮。

## 从一张可交互的卡片开始

```json
{
  "widgets": [
    {"type":"column","gap":12,"style":{"background":"#16493F","padding":16,"radius":18,"fill":true},"widgets":[
      {"type":"text","text":"TRAIL 01","style":{"fontSize":14,"color":"#BCE7D2","bold":true}},
      {"type":"heading","source":"name","style":{"color":"#FFFFFF"}}
    ]},
    {"type":"input","label":"标题","id":"name","initial":"沿溪而上","placeholder":"写下标题","storageKey":"title"},
    {"type":"checkbox","id":"ready","label":"允许保存"},
    {"type":"row","widgets":[
      {"type":"tonalButton","label":"保存","action":"storage.save","target":"name","icon":"check","style":{"enabledWhen":"ready","weight":2}},
      {"type":"textButton","label":"读取","action":"storage.load","target":"name"}
    ]}
  ]
}
```

`text` 和 `heading` 选填 `text` 或 `source` 字段 ID 之一。即使目标字段在后面、其他页面或尚未打开的弹层中，也会解析并检查引用。隐藏不清空字段，脚本可继续读写。模块仍对原始顶层数组编号。

### 容器和定位

| 类型 | 使用方式 |
|---|---|
| `column`、`row`、`flowRow` | 纵向、横排按权重分配、宽度不足时换行。`row` 中有固定宽度的项先占空间，其他子项默认等宽。 |
| `horizontalScroll`、`gridLayout` | 横向滚动容器（单项最多 320 dp）；静态等宽网格，`columns` 默认 2，范围 1–6。原有 `grid` 则是动态数据选择器。 |
| `stack`、`surface` | 按数组顺序叠放，后者在上。子项 `align` 指定左上、居中、右上（跟随阅读方向）；`surface` 为主题面板。 |
| `pager`、`expandable` | 滑动分页（每个子组件一页）；可折叠区域，后者必填 `label`。 |
| `bottomSheet`、`dialogPanel` | 由 `label` 按钮打开底部弹层或自定义对话框，内部可放表单、文本、操作按钮。 |
| `toolbar`、`bottomBar` | 顶部、底部固定操作行，各页同位置只能出现一个。全局项与页面专属项也不能重叠。 |
| `spacer`、`verticalDivider` | 空白和垂直分割线，`size` 为 1–512 dp，默认分别为 12、32。 |

新增容器都用 `widgets` 放置 1–32 个子组件，`gap` 为 0–64 dp（默认 8），标题 `label` 除上述必填项外可选。`card` 仍需标题、1–16 个子组件，禁止直接卡片套卡片。每个顶层组件含自身最多 256 个节点，嵌套最多 6 层；顶层仍采用流式读取。子组件继承页面，`page`、固定栏和悬浮按钮只能在顶层声明。

### 页面、输入与操作

- 根 `navigation`：`none`、`bottom`、`tabs`、`drawer`、`rail`、`auto`。除 `none` 外要有 2–5 页。`auto` 在可用宽度达到 600 dp 时使用侧栏，否则用底栏。原 `bottomNavigation:true` 仍可用，避免与其他模式混用。根 `onRefresh` 填脚本名以支持下拉刷新。
- `input` 可选 `placeholder`、`supportingText`（可翻译），`filled`、`readOnly`（布尔值），`inputType`：`text`、`number`、`decimal`、`phone`、`email`、`uri`、`password`、`pin`。键盘类型是输入提示，后两者只遮挡显示，不加密存储，勿用示例采集真实凭据。`onSubmit` 为单行输入法完成动作的脚本名；多行仅支持 `text`。
- `button`、`outlinedButton`、`textButton`、`tonalButton`、`elevatedButton`、`iconButton`、`imageButton`、`fab`、`extendedFab` 复用[原按钮动作](PACKAGE-FORMAT-ZH.md)和 `page.open`；都要写 `label`。`imageButton` 另需 `path`，相对 `data/`。`fab` 或 `extendedFab` 固定在滚动区域右下角，每页合计至多一个；列表末尾可用 `spacer` 留空。
- 按钮 `icon` 可选：`add`、`back`、`check`、`close`、`delete`、`edit`、`favorite`、`home`、`info`、`menu`、`more`、`next`、`person`、`play`、`refresh`、`search`、`send`、`settings`、`share`、`star`。

### `style` 可选属性

| 属性 | 说明 |
|---|---|
| `width`、`height`、`weight`、`fill` | 宽高 1–2048 dp，权重 1–100；`fill:true` 填满可用宽度。`width` 与权重或填满互斥。 |
| `padding`、`radius`、`elevation` | 内边距 0–96、圆角 0–128、阴影 0–24，单位 dp。 |
| `background`、`border`、`borderWidth` | `#RRGGBB` 或 `#AARRGGBB`；边框宽度 1–16 dp。样式作用在组件外层，原生控件保留自身主题。 |
| `align` | `start`、`center` 或 `end`。文本整行居中可配合 `fill:true`。 |
| `color`、`fontSize`、`bold`、`italic` | 文本、标题、Markdown、输入正文及按钮文字样式，字重和斜体为布尔值，字号 8–96 sp。 |
| `visibleWhen`、`enabledWhen`、`equals` | 前两项填写字段 ID，比较值为 `equals`（默认字符串 `"true"`）。分别控制显示、交互状态。两项同时出现时复用比较值；仅用于 UI 联动，不替代权限校验。 |
