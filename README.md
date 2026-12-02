# IntegApp 3.1（集成应用）

IntegApp 是一个 Android 宿主。它导入 `.integapp` 应用包，并将包中的 JSON 布局渲染为 Jetpack Compose 原生界面。宿主和集成应用共用 Material 3 Expressive 主题，支持跟随系统、浅色和深色模式。可在底栏「设置 → 主题色」选择鸢尾紫、青玉绿或琥珀橙；Android 12 及以上还可选系统动态色。

## 在 Android 上使用

1. 安装 IntegApp APK。最低支持 Android 8.0。
2. 打开应用库，使用「导入应用包」选择 `.integapp`，查看安装详情后确认。
3. 从底栏切换「应用」「软件库」和「设置」，应用库支持按名称或包名搜索。打开集成应用后，使用 Android 边缘返回手势或系统返回键退出。底栏和页面切换保留过渡，集成应用内容在原位淡入。点整张应用卡片打开应用，点右侧齿轮进入应用设置并开启需要的权限。每个应用的开关独立保存，默认关闭。
4. 在应用详情点击「添加到桌面」，按支持固定快捷方式的桌面提示确认。卸载集成应用会清除其本地数据并停用快捷方式。

### 文件访问和系统服务

- 「读取文件」打开 Android 文件选择器，从用户选中的 UTF-8 文档读取文本。「写入文件」用 Android 文件选择器新建或选择保存目标。读取和写入分别授权，每份文本最多 8,192 个字符。
- 在 IntegApp 的「设置 → 系统服务」中检查 Shizuku 或 Dhizuku 的连接并授权宿主。服务需先在设备上安装和启动。
- 在集成应用详情开启对应权限后，`shizuku.info` 可以读取服务 API 版本和 UID，`dhizuku.info` 可以读取服务 API 版本和设备管理方包名。每次调用都会检查集成应用的授权和服务本身的授权。
- 相机通过系统相机拍照后显示缩略图，通知打开时使用 IntegApp 的 Android 通知权限及每个集成应用自己的通知渠道。

### 软件库

进入「软件库 → 导入目录」，选择本地 JSON 文件或输入 HTTPS 链接。导入会按应用 ID 合并条目，同一 ID 以最近导入的版本为准。列表支持按名称、包名和简介搜索，也可以筛选「可安装」和「已安装」。点条目的「查看并安装」后，宿主先下载并校验应用包，再显示许可和安装选项。确认后才下载所选的附加数据并提交安装。

目录示例如下。请将示例 URL 换为实际的 HTTPS 应用包地址。

```json
{
  "format": 1,
  "apps": [
    {
      "id": "com.example.notes",
      "name": "笔记",
      "version": "1.0.0",
      "description": "本地笔记示例",
      "url": "https://example.com/notes.integapp"
    }
  ]
}
```

`description` 与 `sha256` 为可选字段。提供 `sha256` 时须使用包文件的 64 位十六进制摘要，下载后会校验摘要、应用 ID 和版本，再安装。目录上限为 512 KiB，最多保存 200 个导入条目。目录与应用包都支持 HTTPS 重定向。

### Root

在「设置 → 系统服务」的 Root 项打开开关，设备的 Root 管理器会按其配置处理宿主的授权请求。集成应用需在包清单声明 `root` 权限，并在自己的应用设置里开启该权限。`root.info` 读取经过授权的 Root UID。关闭宿主的 Root 开关会立刻阻止后续的集成应用 Root 请求。

### 安装与数据

安装器先校验并准备应用包，再展示版本、声明的权限、许可证和安装选项。选择附加数据后可看到预计下载量。协议需要手动同意。下载数据按清单校验字节数与 SHA-256，成功后一起提交。失败的事务会清理临时内容。最近 120 条安装事件会保留，可在底栏「开发者」查看。

### 语言

在「设置 → 语言」可以选择跟随系统、简体中文或 English。默认跟随设备语言，未提供翻译的设备语言使用英文界面。安装包内的名称、文案和许可协议由应用作者提供。

### 开发者选项

在设置底部连点版本号七次，打开「开发者」标签页。绘图选项包括触摸提示、指针位置、重绘提示、布局边界和 IntegApp 内的动画缩放。

启用「动态调试」后，集成应用底部会显示英文终端。输入 `help` 查看指令，输入 `lan on` 开启当前应用的局域网调试端口。详细用法见 [调试手册](docs/DEBUGGING.md)。

### 模块应用

在「设置 → 模块应用」导入模块 JSON，查看目标后再启用。模块可调整 IntegApp 首页标题、软件库入口，以及指定版本集成应用的组件文字和可见性。模块格式见 [开发文档](docs/DEVELOPMENT.md#模块应用)。

### 日志

安装记录和调试记录按时间倒序显示为可长按选择的纯文本。日志框保留每行原有长度，左右滑动可查看长行。可按日志来源、应用、事件类别和关键词查找。安装流程记录可在「安装」筛选下查看。「导出文本」保存当前筛选结果。清空前会提示本次操作涉及的日志范围。运行信息面板显示设备 API、应用包和包内入口以及开启的权限。

新记录的事件类别和消息使用英文，与界面语言无关。升级前的日志正文保留原文，应用名称等由安装包提供的内容也保留原文。调试记录最多保留 250 条，输入内容、用户文件路径、通知正文和服务返回值不写入日志。

## 打包自己的原生应用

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
| `heading`、`text` | `text`，最多 400 个字符 |
| `image` | `path` 指向应用自己的数据资源，`label` 为图片说明 |
| `input` | 唯一 `id`、`label`、可选 `lines`（1–6）和可选 `storageKey` |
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

布局最多 120 个组件、8 个输入框和 8 张图片，JSON 布局上限 64 KiB。压缩包最多 2 GiB，解包总量最多 4 GiB，共最多 16,384 个条目。原始二进制资源放在 `data/`，单个打包资源最多 1 GiB。清单 `manifest.json` 最多 1 MiB。图标限 512 × 512 像素。布局图片会按需解码，单边最多约 1,024 像素。此前的 HTML 入口需要按格式 2 重新制作。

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

`value` 和 `other` 可填字符串或 `{"field":"输入框ID"}`。单个脚本最多 64 条指令，一个布局最多使用 48 个脚本。脚本只能调用表中的操作。键值数据按应用隔离，与 `storage.save` 和 `storage.load` 共用，每个应用最多 512 条键值及 4 MiB。脚本内的数据更改在全部指令成功后保存。

## 构建宿主

使用 JDK 17 或更新版本、Android SDK Platform 36。项目使用 Compose Material 3 1.5.0-alpha01 的 Expressive API。可在 Android Studio 打开项目，也可以从项目根目录构建。

```bash
./gradlew :app:assembleDebug :app:lintDebug
```

输出位于 `app/build/outputs/apk/debug/app-debug.apk`。覆盖安装要求两版 APK 使用同一密钥签名。用自己原来的签名构建，可以保留 Android 设备上的宿主数据。


### 构建可覆盖升级的调试 APK

官方调试 APK 自 2.1.0 起使用同一个签名证书。分发前，请使用原签名密钥构建。

```bash
./gradlew -PintegappSigningKeystore=/path/to/integapp-debug.keystore :app:assembleDebug
```

构建会检查密钥条目以及证书的 SHA-256 指纹。原密钥需要独立保管。省略该参数时，Android Studio 可使用本机默认调试密钥构建开发版。2.0.0 的证书与 2.1.0 不同。

### Android 12 模拟器

测试使用 AOSP Android 12（API 31，x86_64）。在已安装 Android SDK 命令行工具的环境中，可以创建同版本的虚拟设备。

```bash
sdkmanager "emulator" "platform-tools" "system-images;android-31;default;x86_64"
avdmanager create avd -n IntegAndroid12 -k "system-images;android-31;default;x86_64"
emulator -avd IntegAndroid12
```


## 项目信息

- [开发文档](docs/DEVELOPMENT.md)
- [调试手册](docs/DEBUGGING.md)
- [变更记录](CHANGELOG.md)
- [第三方声明](THIRD_PARTY_NOTICES.md)

Copyright © 2026 YKZStudio.
