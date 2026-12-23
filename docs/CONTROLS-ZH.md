# 格式 2 · 原生控件

[English](CONTROLS.md) · [控件、页面与翻译](WIDGETS-ZH.md) · [脚本](SCRIPTS-ZH.md)

控件是字段，不是动作。每个控件都要有 `type`、全布局唯一且符合 `[A-Za-z][A-Za-z0-9_]{0,39}` 的 `id`，以及最多 240 个 UTF-16 单元的 `label`。它们可以放在页面或卡片里。标签支持翻译；选项值和字段值与界面语言无关。字段一律保存**字符串**，包括数字、布尔值和数组。用默认值时省略 `initial`，显式填写空字符串或纯空白无效。

## 可直接试用的示例

将下面的布局与脚本文件配套使用。勾选多个训练日，拖动两个滑块，然后点“保存时长”。重新打开应用时会恢复已保存的字段。点“读取时长”可以撤掉尚未保存的时长调整。

```json
{
  "scripts": "logic.json",
  "widgets": [
    {"type":"multiChoice","id":"days","label":"训练日","storageKey":"days","onChange":"saveDays",
     "options":[{"value":"mon","label":{"default":"Monday","zh":"周一"}},{"value":"fri","label":"周五"}],
     "initial":"[\"mon\"]"},
    {"type":"rangeSlider","id":"interval","label":"时长（分钟）","min":5,"max":90,"initial":"15,45","storageKey":"minutes"},
    {"type":"button","label":"保存时长","action":"storage.save","target":"interval"},
    {"type":"button","label":"读取时长","action":"storage.load","target":"interval"},
    {"type":"timePicker","id":"start","label":"开始时间","initial":"09:30"},
    {"type":"colorPicker","id":"accent","label":"队伍颜色","initial":"#1463FF"}
  ]
}
```

`logic.json`：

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

## 选择与文本

只有下表注明的控件才需要 `options`。每组 1–32 项，例如 `{"value":"train","label":"乘火车"}`。每项的 `value` 非空、唯一，最多 80 个 UTF-16 单元；`label` 最多 120 个。单选默认选中**第一项的值**。`initial` 填选项值，而非标签或序号。

| `type` | 交互方式 | 字段值 |
| --- | --- | --- |
| `switch`、`checkbox`、`toggleButton` | 开关、复选框或带开关文字的原生切换按钮。不需要 `options`。 | `"true"` 或 `"false"`（默认）。 |
| `radio`、`dropdown` | 纵向单选组或下拉按钮。 | `options` 中的一个值。 |
| `chips`、`segmented`、`tabs` | 自动换行的选项块、相连的分段按钮或可滚动标签页。标签页只改变字段，不负责页面跳转。 | `options` 中的一个值。 |
| `spinner`、`popupMenu` | Android 原生下拉选择器，或点击按钮打开带选中标记的原生弹出菜单。 | `options` 中的一个值。 |
| `multiChoice` | 可独立勾选任意数量的 `options`。 | 按选项顺序排列、无重复的紧凑 JSON 数组**字符串**，默认 `"[]"`。 |
| `autoComplete` | 自由输入或从 `options` 选择建议。按标签和值匹配，忽略大小写；点选后写入选项值。 | 单行文本，默认空。 |
| `search` | 输入查询词，点放大镜或键盘搜索键提交，也可以清空。不需要 `options`；搜索逻辑由脚本实现。 | 单行文本，默认空。 |

`multiChoice` 的写法是 `"initial":"[\"mon\",\"fri\"]"`，而非直接嵌套 JSON 数组。数组内部只转义引号和反斜杠，保留 `/` 和中文等非 ASCII 字符。脚本可以直接用 `array.length` 和 `array.get` 读取。运行时写入的数组会去重并按选项顺序排列；含未知值或格式不正确时回退到初值。

## 数字和范围

`min`、`max` 是 JSON 整数，除注明外默认分别为 `0`、`100`，须符合 −1,000,000 ≤ `min` < `max` ≤ 1,000,000。`initial` 是范围内的十进制整数**字符串**，不带多余的前导零、正号或小数点。单个数字默认取 `min`。

| `type` | 交互方式和附加限制 |
| --- | --- |
| `slider`、`seekBar` | Material 滑块或 Android 原生拖动条。 |
| `stepper` | 用减号、加号按钮逐次减一或加一；到边界后禁用对应按钮。 |
| `numberPicker` | 原生数字滚轮，首尾不循环。支持负数；`max - min` 最多 10,000。 |
| `rating` | 整星评分，带清空按钮。`min` 固定为 0；`max` 为 1–10，默认 5。 |
| `rangeSlider` | 两个滑块，值为无空格的 `"下限,上限"`，满足 `min ≤ 下限 ≤ 上限 ≤ max`。默认取两个边界。 |

## 日期、时间与颜色

| `type` | 交互方式 | 字段值与默认值 |
| --- | --- | --- |
| `date`、`time` | 弹窗选择日期或时间。 | 未设初值时为空，选择后才有值。 |
| `calendar`、`datePicker` | 内嵌月历或内嵌日期滚轮。 | 1900–2100 年内的真实日期，格式 `YYYY-MM-DD`；默认本地当天。 |
| `timePicker` | 内嵌原生时间选择器，界面遵循设备时制。 | 始终以 24 小时制 `HH:mm` 保存；默认当前本地时间，精确到分钟。 |
| `colorPicker` | 单独调整红、绿、蓝三个通道，查看色块和精确色值。 | 大写 `#RRGGBB`，默认 `#000000`，无透明度。 |

弹窗控件沿用内嵌控件的日期和时间格式。日期、时间控件中只有弹窗类型可以在运行时清空。内嵌类型在加载布局时确定默认值，不会在页面显示期间自动走时。

## 脚本、草稿和存储

- `onChange` 指定脚本名，用户操作时**先更新字段，再执行脚本**。滑块、颜色通道和拖动条在松手时触发。`search` 和 `autoComplete` 输入时立即更新草稿，在提交、清空或选择建议时运行脚本，而非每次按键都执行。其他控件在用户变更值时直接触发。宿主忙碌期间禁用交互。
- `{"field":"interval"}` 读取字段，`{"op":"field.set","target":"interval","value":"20,30"}` 设置字段。脚本回写、初始绑定和读取存储都不会再触发 `onChange`。
- 配置 `storageKey` 后可以用 `storage.save` 和 `storage.load` 按钮保存、读取，启动时也会读取对应的值。单纯编辑**不会自动保存**。重建时优先采用未保存草稿，其次是存储值、`initial`、控件默认值。示例在训练日变更时用 `data.put` 写入相同的键，实现自动保存。
- 运行时遇到无效值会回退到初值。超出范围的有效整数会限制在边界内；上下限颠倒视为无效。运行时写入的小写 RGB 会转成大写。`search`、`autoComplete`、`multiChoice` 的 `initial` 最多 8,192 个 UTF-16 单元，其他控件最多 80 个。编辑器会拒绝超长输入；加载自由文本时会在不拆分代理对的前提下截断，并把控制字符替换为空格。
