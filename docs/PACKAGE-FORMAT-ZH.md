# 集成应用包格式

[English](PACKAGE-FORMAT.md)

**0.4.2 扩展（仍为格式 2）**：[版本、作者签名及迁移](UPDATES-ZH.md) · [多语言、组件与页面](WIDGETS-ZH.md) · [JSON、数组、循环及 HTTPS](SCRIPTS-ZH.md) · [软件库与模块](CATALOG-ZH.md)。下文列出向后兼容的基础功能。

一个 `.integapp` 是 ZIP 文件。包根目录放 `manifest.json`，另放入口布局 JSON 和可选 PNG 图标。以下示例声明文件读取能力。

```json
{
  "format": 2,
  "id": "com.example.notes",
  "name": "我的笔记",
  "version": "1.0.0",
  "entry": "layout.json",
  "permissions": ["fileRead"]
}
```

```json
{
  "widgets": [
    {"type": "heading", "text": "笔记"},
    {"type": "input", "id": "note", "label": "笔记内容", "lines": 4, "storageKey": "note"},
    {"type": "button", "label": "保存到本地", "action": "storage.save", "target": "note"},
    {"type": "button", "label": "打开文本文件", "action": "file.read", "target": "note"}
  ]
}
```

| 组件 | 字段 |
| --- | --- |
| `heading`、`text` | `text` |
| `image` | `path` 指向应用自己的数据资源，`label` 为图片说明 |
| `input` | 唯一 `id`、`label`、可选 `lines`（正整数，默认为 1）和可选 `storageKey` |
| `button` | `label`、`action`，部分操作使用 `target` 或 `text` |

| 按钮操作 | 应用权限 | 补充字段 |
| --- | --- | --- |
| `root.info` | Root | 读取已授权的 Root UID（宿主 2.4 起） |
| `graphics.benchmark` | 无 | 供已安装的旧版 3D 包调用 |
| `script.run` | 本地应用数据 | `script` 对应布局声明的脚本 ID |
| `storage.save`、`storage.load` | 本地应用数据 | `target`，对应带 `storageKey` 的输入组件 |
| `clipboard.copy` | `clipboard` | `target` 对应的输入组件 |
| `notifications.show` | `notifications` | `text`，通知正文 |
| `camera.preview` | `camera` |  |
| `file.read`、`file.write` | `fileRead`、`fileWrite` | `target` 对应的输入组件 |
| `shizuku.info` | `shizuku` |  |
| `dhizuku.info` | `dhizuku` |  |

播放器按可见范围呈现组件并按需解码图片。可以用空的 `widgets` 数组。输入框超过可见高度时可在框内滚动。旧版 HTML 入口可转换为格式 2 的 JSON 布局。

通用打包规则适用于所有文件。压缩包最多 2 GiB，解包总量最多 4 GiB，共最多 16,384 个条目。`manifest.json` 最多 1 MiB，普通 JSON、PNG 和 TXT 文件各最多 8 MiB，`data/` 下单个打包资源最多 1 GiB。图标限 512 × 512 像素，布局图片解码时会缩到单边约 1,024 像素以内。

使用 Python 3.10 或更新版本打包。

```bash
python3 tools/pack.py path/to/project output.integapp
```

### 许可证、可选组件和安装时下载

在 format 2 的 `manifest.json` 增加这些可选字段。此处的 SHA-256 对应 5 字节 UTF-8 文本 `hello`。替换 URL 时请同时填写实际资源大小和摘要。

```json
{
  "license": {"title": "许可协议", "file": "license.txt"},
  "options": [{"id": "extras", "label": "附加词库", "default": false}],
  "downloads": [{
    "path": "dictionary.txt",
    "url": "https://example.com/dictionary.txt",
    "bytes": 5,
    "sha256": "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
    "option": "extras"
  }]
}
```

许可文件应为包内 UTF-8 TXT，最多 64 KiB。`downloads` 每项使用 HTTPS URL、相对资源路径、准确字节数和 SHA-256。省略 `option` 表示必需资源。每个安装包最多声明 256 项下载资源、64 个选项，下载总声明上限为 16 GiB。解包和下载所选资源前会检查剩余空间。布局图片和脚本可以用同一路径读取下载资源或包内 `data/` 资源。

### 声明式脚本

在布局 JSON 的根对象中添加 `"scripts": "logic.json"`。按钮使用 `{"type":"button","label":"保存","action":"script.run","script":"save"}`。脚本文件可以这样写。

```json
{
  "scripts": {
    "save": [
      {"op":"data.put","key":"note","value":{"field":"note"}},
      {"op":"status","value":"保存完成"}
    ]
  }
}
```

| 操作 | 参数和行为 |
| --- | --- |
| `field.set` | 将 `value` 写入 `target` 输入框 |
| `data.get` | 将 `key` 的值读入 `target` |
| `data.put` | 将 `value` 持久化到 `key` |
| `data.remove` | 删除 `key` |
| `asset.text` | 将 `path` 对应的 UTF-8 数据资源读入 `target`，读取上限 32 KiB |
| `option.get` | 将 `key` 对应的安装选项写入 `target`，值为 `true`、`false` 或空文本 |
| `status` | 显示 `value` |
| `if.equal` | 比较 `value` 与 `other`。不相等时向前跳过 `skip` 条指令 |
| `text.trim`、`text.upper`、`text.lower` | 将 `value` 去除首尾空白、转大写或转小写后写入 `target`，大小写转换不依赖系统语言 |
| `text.length` | 将 `value` 的 Unicode 码点数写入 `target`，并非字节数或字素簇数 |
| `text.concat` | 将 `value` 和 `other` 依次拼接后写入 `target` |
| `math.add`、`math.subtract`、`math.multiply`、`math.divide` | 用 `value` 加、减、乘或除以 `other`，结果写入 `target` |
| `if.blank` | `value` 为空或全是空白时继续，否则跳过 `skip` 条 |
| `if.contains` | `value` 包含 `other` 时继续，区分大小写，否则跳过 `skip` 条 |
| `if.greater`、`if.less` | `value` 的数值大于或小于 `other` 时继续，否则跳过 `skip` 条 |

文本、计算及新增的四个条件指令要求宿主 0.4 及以上，包格式仍为 2。`skip` 是正整数，最大为剩余指令数。输入和文本字面量上限为 8,192 个 UTF-16 单元，生成的文本超限时截断且不拆开代理对。计算和数值比较使用十进制字符串，允许正负号、ASCII 数字和小数点，不接受科学计数法；去除首尾空格、制表符和换行后最多 128 个字符。结果也限 128 字符，除法按 HALF_UP 四舍五入至小数点后最多 12 位。数字无效、除数为零或计算溢出时终止脚本，不提交数据。可运行示例见[计数器示例](../examples/starters/zh/counter/logic.json)。

`value` 和 `other` 可填字符串、语言映射或 `{"field":"字段ID"}`。单个脚本最多 64 条源指令，一个布局最多使用 48 个脚本。0.4.2 的扩展指令和执行上限见[脚本参考](SCRIPTS-ZH.md)；JSON 和 HTTPS 结果超长时会报错而非截断。键值数据按应用隔离，与 `storage.save` 和 `storage.load` 共用，每个应用最多 512 条键值及 4 MiB。脚本内的数据更改在全部指令成功后保存。
