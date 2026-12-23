# 软件库 · IntegApp 0.4.2

[English](CATALOG.md) · [应用包格式](PACKAGE-FORMAT-ZH.md) · [模块应用](DEVELOPMENT-ZH.md#模块应用)

## 浏览、检查更新与审核

1. 在「软件库 → 导入目录」选择本地 JSON 文件，或输入 HTTPS 链接。本地文件只导入一次；成功导入的链接会保存在本机。主动导入会替换同类型、同 ID 的条目，请先核对来源。
2. 可按名称、ID、简介、版本、作者或分类搜索，不区分大小写。分类可与「可安装」「已安装」「有更新」「官方认证」「模块」组合筛选。「详情」列出下载地址、预期 SHA-256 和版本历史。点击图片来源才会加载所选截图，浏览列表时不会请求图片。
3. 「检查更新」会刷新已保存的链接，将目录版本与已安装应用比较，并报告更新数和刷新失败数。未保存链接时只检查本机目录。刷新失败会保留该源的旧条目。刷新可以添加新 ID，但不会接管本机或其他源的条目，也不会将已有条目退回旧版本。源中消失的条目仍保留。可在「导入目录 → 移除链接」停止刷新该源，已有条目不受影响。最多保存 5 个链接，不会定时拉取或自动安装。
4. 点击「查看更新」或「查看并安装」。安装器在展示安装确认前校验下载包的 SHA-256、应用 ID 和版本。缺少摘要的旧目录仍可浏览，下载前请导入含摘要的新版目录。历史版本只展示更新说明，不提供旧包下载。
5. 「社区投稿」接受一条粘贴的 JSON 对象（也可用只含一个条目的完整目录），上限 32 KiB，必须有摘要。投稿仅保存在本机，不上传。待审队列独立持久化，最多 20 条，同类型同 ID 不重复，待审内容不可安装。「审核投稿 → 接受」将条目加入本机软件库；「拒绝」从队列移除。接受既不授予官方认证，也不会安装。目录备份只包含已发布的条目，不包含待审队列和刷新链接。

## 格式 1

示例（请替换示例链接和应用包摘要）：

```json
{
  "format": 1,
  "apps": [
    {
      "id": "demo.note",
      "name": "Notes",
      "version": "1.10",
      "description": "Offline notebook",
      "author": "Alice",
      "category": "Tools",
      "url": "https://example.org/notes.integapp",
      "sha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
      "screenshots": ["https://example.org/notes.png"],
      "history": [{"version":"1.10","date":"2026-01-02","notes":"Added search"}]
    },
    {
      "type": "module",
      "id": "demo.theme",
      "name": "Ocean",
      "version": "1",
      "url": "https://example.org/ocean.json",
      "sha256": "f4cd8f039886ce711bff8cf545203dce5e7bcd77febca58b812293636f096744"
    }
  ]
}
```

* UTF-8 JSON；导入和合并后的目录均不超过 512 KiB，包含 1–200 条；嵌套不超过 16 层，键名不得重复，每个对象或数组最多 512 项。`type` 默认为 `app`，分发模块 JSON 时填 `module`。`(type, id)` 组合必须唯一，应用与模块的 ID 空间独立。
* 必填字符串：`id`（80，使用应用包 ID 格式）、`name`（48）、`version`（40）、`url`（2048）。选填：`description`（240）、`author`（80）、`category`（40）。括号内为 UTF-16 代码单元上限。请避免首尾空格、控制字符及文字方向覆盖符。`sha256` 是对**实际下载文件原始字节**计算的 64 位十六进制摘要（`sha256sum 文件名`），读取时转为小写。模块、投稿、签名条目及安装均要求摘要。
* `history` 可选，按展示顺序列出至多 20 个对象，各含 `version`（40）及选填的 `date`（24）、`notes`（480）。`screenshots` 可选，最多 6 个 HTTPS 地址，支持 PNG、JPEG、WebP，每张不超过 2 MiB，单边不超过 4096 像素，总像素不超过 8,388,608，预览采样至最长边不超过 1024。目录、下载和截图的 URL 均须使用 HTTPS，禁止附带用户信息和片段；重定向同样检查，最多 5 次。
* 「查看模块 → 导入模块」会校验 SHA-256，解析模块并核对 ID 和名称。模块最大 65,536 字节。示例模块摘要对应以下 UTF-8 内容，末尾没有换行：`{"format":1,"id":"demo.theme","name":"Ocean","host":{"homeTitle":"Ocean"}}`。导入时默认关闭，请到「设置 → 模块应用」核对作用目标再启用。模块格式没有已装模块版本字段，目录版本仅供展示；替换时请先在设置中移除旧模块。

## 官方认证

哈希只能检测下载内容是否与目录相符，无法证明目录发布者的身份。「官方认证 · 签名已验证」要求每个条目经过内置 IntegApp 发布公钥的 RSA 验签。对应发布证书 SHA-256 为 `5f63f3d2a5903f6ff10133b62fd06a764d584208459b2fc4453b88c4433bb670`。目录自称 `official`、作者名称、自带密钥、域名或本机审核均不能授予认证。未签名条目不得替换已有官方条目。若提供签名但验证失败，则整份目录导入失败。签名覆盖截图地址，不保证图片服务器实际返回的内容。应用包作者签名与目录认证是两套独立验证。

仅供发布维护者：签名前逐条审核，独立核对文件摘要。在离线环境准备 Python 3.10+、`cryptography` 和发布 PKCS#12，通过密钥管理器设置 `INTEGAPP_SIGNING_PASSWORD`，执行：

```sh
python3 tools/sign_catalog.py reviewed.json --keystore /secure/release.p12 --output signed.json
```

工具先比对发布证书指纹，再逐条签名并写入新文件。仅发布生成的目录和公开资源。社区发布者请省略 `signature`。

`signature` 为 SHA256withRSA（PKCS#1 v1.5）结果的标准 Base64。将以下字段编码为 UTF-8，相邻字段间用一个 NUL 字节分隔，末尾不另加分隔符：`IntegApp-Catalog/1`、`type`、`id`、`name`、`version`、`description`、`url`、小写 `sha256`、`author`、`category`、十进制截图数量、按顺序排列的各截图 URL、十进制历史数量、每条历史依次写入 `version`、`date`、`notes`。缺省的可选字符串为空串，缺省数组的数量为 `0`。JSON 排版和键顺序不影响验签。
