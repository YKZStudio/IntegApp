# 0.4.2 · 集成应用更新、签名与数据迁移

[English](UPDATES.md) · [包格式](PACKAGE-FORMAT-ZH.md) · [软件库](CATALOG-ZH.md)

本页讲的是宿主内的 `.integapp`，不是 Android APK 的签名或降级。安装前先**保存并退出正在编辑的页面**。旧编辑器中的未保存草稿不会跨版本写入。

## 更新与授权

- 本地导入和软件库下载使用同一安装器。包 ID 相同即检查新旧版本：高版本更新，同版本覆盖，低版本需另行勾选。建议使用 `1.9.0`、`1.10.0-rc.1`、`1.10.0` 这样的版本号。按数字段比较，忽略开头的 `v`、末尾的零段和 `+` 构建信息，预发布在正式版前面。
- 在安装页核对版本、更新日志、作者信息和公钥指纹。已安装版本未签名时，更新前须明确确认信任来源；原包已签名时，新包必须由同一把密钥签名。降级同样适用。安装器不会根据作者名称自动认定身份。
- 安装时逐项选择新权限，默认关闭；已撤销的权限不自动打开。仍在清单中、审核时及提交时都有效的应用内授权才会保留。Android 系统权限和外部服务仍由系统或服务另行检查。旧安装选项按 ID 作为新默认值，许可需重新确认。
- 新包、勾选的下载资源、选项、授权和数据先在同一文件系统的临时目录准备并校验。提交时读取最新保存数据，完成迁移和回读后再置换目录，并保留快捷方式所用的安装实例。新版本有独立修订号，正在运行的旧编辑器不能覆盖新数据。失败时恢复旧目录；进程意外结束则在下次启动按回滚目录恢复或清理。只保证**单个应用**的本地更新，网络请求等外部效果不在事务内。

## 清单示例

```json
{
  "format": 2,
  "id": "com.example.notes",
  "name": {"default":"Notes", "zh":"笔记"},
  "version": "1.1.0",
  "author": "Example Studio",
  "entry": "layout.json",
  "permissions": ["clipboard"],
  "changelog": {"default":"Added tags", "zh":"新增标签，保留正文。"},
  "dataVersion": 2,
  "migrations": [
    {"from":1, "to":2, "rename":{"note":"body"}, "defaults":{"tags":"[]"}},
    {"from":2, "to":1, "rename":{"body":"note"}}
  ]
}
```

清单使用 UTF-8 JSON，键名不得重复，嵌套最多 16 层，每个对象或数组最多 512 项。`dataVersion` 默认为 1，范围 1–10000，与显示版本相互独立。`migrations` 最多 64 步，每步必须连接相邻的整数版本，相同方向的边唯一。升级在新包中查找完整路径；降级先读目标包，再从当前安装包补齐反向步骤。缺少路径、两个来源写同一目标、覆盖已有无关值、超出存储上限都会终止更新。`rename` 同步重命名已有键（可互换），`defaults` 只补缺失的字符串值，空字符串也算已有值。没有自动删除；降级后示例中的 `tags` 仍保留。仅在更新已有安装时执行迁移；全新安装从空数据开始。布局 `storageKey` 和脚本键也要跟随迁移更新。

`name`、`description` 和 `changelog` 支持[本地化](WIDGETS-ZH.md)，分别限制为 48、240、4096 个 UTF-16 单元。更新日志可以换行。`author` 为最多 100 单元的单行文本。

## 生成签名包

使用 Python 3.10+ 和 OpenSSL。首次创建密钥，之后**复用同一私钥**。私钥及输出文件请放在包源码目录之外，私钥单独加密保管。

```sh
umask 077
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out author.pem
openssl pkey -in author.pem -pubout -outform DER | openssl dgst -sha256
python3 tools/pack.py path/to/project Notes.integapp --sign-key author.pem
```

### 试一次升级和降级

可用同一把测试密钥打包[升级便笺 1.0](../examples/updates/v1/) 和 [2.0](../examples/updates/v2/)。

```sh
python3 tools/pack.py examples/updates/v1 Note-1.integapp --sign-key author.pem
python3 tools/pack.py examples/updates/v2 Note-2.integapp --sign-key author.pem
```

导入 1.0，勾选剪贴板，输入 `## 你好` 并保存。导入 2.0 检查指纹、新增的文件写入权限默认关闭、正文保留且出现标题预览。修改正文并保存，再导入 1.0，明确选择降级，检查反向迁移后的正文。可以在独立的 IntegApp QA 中完成此测试。

### 验证签名

将第二条 OpenSSL 命令输出的 SHA-256 经可信渠道提供给用户核对。签名要求 `author` 非空，公钥为 2048–4096 位 RSA。打包工具将 Base64 编码的 DER SubjectPublicKeyInfo 写入包内清单 `signingKey`，不改源文件。签名文本以 `IntegApp-v1\n` 开头，接着按路径 ASCII 排序，每个普通文件一行 `小写 SHA-256 两个空格 路径\n`，使用文件原始字节，包含修改后的清单，排除 `META-INF/signature.txt` 本身。该文件存放 Base64 的 SHA256withRSA 签名。外部下载由签名清单中的长度和 SHA-256 约束。

这证明包内容与密钥的对应关系；首次安装时要独立核对指纹。与软件库的**官方认证**、宿主 APK 发布证书是不同的信任判断。无 `--sign-key` 仍可打包旧版格式 2 应用。
