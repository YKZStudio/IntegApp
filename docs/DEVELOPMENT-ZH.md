# 开发文档

[English](DEVELOPMENT.md)

使用 JDK 17 及以上和 Android SDK 36 构建：

```sh
python3 -m unittest discover -s tools -v
./gradlew --continue :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease
```

宿主最低支持 Android 8.0。Python 3.10+ 用于测试打包、独立示例应用与调试客户端。推送源码、提交 PR 或手动运行 CI 会执行以上检查，并核对 APK 包名与不可调试属性、留存测试和 Lint 报告。默认输出 `app/build/outputs/apk/release/app-release-unsigned.apk`，签名前不能安装。应用包和脚本见[应用包格式](PACKAGE-FORMAT-ZH.md)，软件库目录见[使用指南](USER-GUIDE-ZH.md#软件库)。

默认单 worker、关闭并行项目，Kotlin 在 Gradle 进程内编译（堆 896 MiB、元空间 384 MiB），测试进程单开、堆 224 MiB。在资源较少的 Linux 主机上建议逐项执行，例如 `nice -n 16 ionice -c 3 taskset -c 0 ./gradlew --no-daemon --max-workers=1 :app:testReleaseUnitTest`（选择系统允许的 CPU）。这些是各进程的限制，并非总驻留内存上限。集成应用签名另需 OpenSSL，见[更新与签名](UPDATES-ZH.md)。

本地试用可执行 `./gradlew --no-daemon :app:assembleDebug`，安装 `app/build/outputs/apk/debug/app-debug.apk`。它使用调试签名、名称 IntegApp QA 和独立包名 `io.integapp.android.qa`，可与正式宿主共存，应用和数据独立。它不用于验证宿主 APK 的同签名覆盖升级。

日常 CI 包含备份故障注入、回滚恢复、编辑长度和导入校验回归测试。测试使用临时目录和模拟的 Android 文件、偏好设置接口，不会接触设备数据。可用 `./gradlew :app:testReleaseUnitTest --tests '*Backup*'` 单独检查备份。系统文件选择器、Activity 重建和真实存储仍需真机验证。

release 开启 R8 优化、混淆与资源裁剪。CI 检查映射文件中实际发生的应用类改名，并保存未签名 APK 七天。请将对应构建的 `app/build/outputs/mapping/release/mapping.txt` 与 APK 摘要一起私下归档，便于用 Retrace 还原崩溃堆栈。

官方 APK 自 0.3.3 起改用新的签名证书。它取代 3.2.1 使用的证书，Android 无法在 3.2.1 及更早版本上直接覆盖安装：请先保留 `.integapp` 安装包，导出各集成应用支持导出的数据，卸载旧版 IntegApp，安装新版后再重新导入。卸载会清除 IntegApp 的本地数据，包括设置和已安装的集成应用。

当前证书指纹（DER 证书的 SHA-256）：

```text
5F:63:F3:D2:A5:90:3F:6F:F1:01:33:B6:2F:D0:6A:76:4D:58:42:08:45:9B:2F:C4:45:3B:88:C4:43:3B:B6:70
```

构建官方 APK 时，使用包含 `integapp-release` 条目的私有 PKCS #12 密钥库，在环境中安全设置 `INTEGAPP_SIGNING_PASSWORD`，然后运行以下命令。

```sh
./gradlew :app:assembleRelease -PintegappSigningKeystore=sign.p12
```

构建会检查私钥条目和证书指纹。请妥善备份密钥库和密码。只有 release 使用该签名，输出为 `app/build/outputs/apk/release/app-release.apk`，省略密钥时不会回退到调试签名。

## 发布发行版

在 `app/build.gradle.kts` 中直接设置显示版本 `releaseVersion`，每次发布递增 `versionCode`（0.4.2 为 26）。`0.` 前缀仍表示预发行，与 Android 构建类型无关。发布前使用已签名的候选包完成[真机回归清单](DEVICE-REGRESSION-ZH.md)。发布流程会检查包名、版本名、不可调试标志和签名证书。

分支和文件名使用 APK 的显示版本。例如，将签名后的 `IntegApp-0.4.2-release.apk` 放在 `distribution/v0.4.2` 分支，在 `.release/SHA256SUMS` 中记录校验和，并在 `.release/SOURCE` 中记录源码提交 SHA。英文说明写入 `.release/NOTES.md`，简体中文说明写入 `.release/NOTES-ZH.md`。流程会合并两份说明、上传 `IntegApp.apk` 和六个独立应用包，并将 `v0.` 版本标为预发行。修改已发布的说明时，流程会先核对标签和现有 APK。

在发行分支上为每个应用生成中英文安装包。

```bash
mkdir -p .release/apps
for lang in en zh; do
  for pair in note:QuickNote text:TextTools counter:Counter; do
    python3 tools/pack.py "examples/starters/$lang/${pair%:*}" ".release/apps/${pair#*:}-$lang.integapp"
  done
done
```

## Android 12 模拟器

用 Android SDK 命令行工具创建 AOSP Android 12（API 31，x86_64）虚拟设备。

```sh
sdkmanager "emulator" "platform-tools" "system-images;android-31;default;x86_64"
avdmanager create avd -n IntegAndroid12 -k "system-images;android-31;default;x86_64"
emulator -avd IntegAndroid12
```

## 模块应用

模块是 UTF-8 JSON 文件。文档上限为 64 KiB。导入后默认停用，设置页会显示目标。多模块启用时，后导入的模块覆盖同一标题或文字，隐藏规则叠加。停用或移除模块即可恢复。模块改变的是宿主绘制结果，原安装包及其权限保持原样。

```json
{
  "format": 1,
  "id": "com.example.workspace-style",
  "name": "Workspace styling",
  "host": {
    "homeTitle": "工作台",
    "hideCatalog": true
  },
  "apps": [
    {
      "id": "com.example.notes",
      "version": "1.0.0",
      "title": "工作笔记",
      "labels": { "1": "最近使用的笔记" },
      "hideWidgets": [3]
    }
  ]
}
```

`host` 和 `apps` 至少有一个。应用规则匹配包 ID 和完整版本号，组件编号从 1 开始，对应原始布局顺序。只有由 IntegApp 承载且允许调试的包可以应用这些规则。模块可修改宿主首页标题和软件库入口，可添加集成应用标题、更改组件标签或隐藏组件。

## 主要实现

- `Packages.kt` 校验与安装应用包，并保管清单和数据。
- `NativeLayout.kt` 和 `RunnerActivity.kt` 解析布局并渲染原生组件。
- `ScriptDebugger.kt` 管理脚本执行暂停状态和输入变量。
- `LanDebugServer.kt` 负责局域网传输，命令仍由当前应用的调试策略和控制台处理。
