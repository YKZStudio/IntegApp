# Development

[简体中文](DEVELOPMENT-ZH.md)

## Build and sign

Use JDK 17 or newer and Android SDK Platform 36. Open the project in Android Studio or run from the repository root.

```sh
python3 -m unittest discover -s tools -v
./gradlew --continue :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease
```

Python 3.10+ runs packager, example app and debugger client tests. CI runs these checks on source pushes, pull requests and manual dispatch, checks the package ID and non-debuggable manifest, and archives test and lint reports. The default output `app/build/outputs/apk/release/app-release-unsigned.apk` must be signed before installation. The minimum supported version is Android 8.0. See the [package format](PACKAGE-FORMAT.md) for layout and script authoring, and the [user guide](USER-GUIDE.md#software-library) for the catalog schema.

Build defaults: one worker, no parallel projects, Kotlin in the Gradle VM (896 MiB heap, 384 MiB metaspace), one 224 MiB test fork. On constrained Linux hosts run one task at a time with `nice -n 16 ionice -c 3 taskset -c 0 ./gradlew --no-daemon --max-workers=1 :app:testReleaseUnitTest` (choose an allowed CPU). These are per-process limits, not a total RSS guarantee. Signing integrated apps uses OpenSSL; see [Updates](UPDATES.md).

For local trials run `./gradlew --no-daemon :app:assembleDebug` and install `app/build/outputs/apk/debug/app-debug.apk`. IntegApp QA uses a debug signature and a separate package ID (`io.integapp.android.qa`), so it can coexist with the regular host with independent data. It does not test in-place Android upgrades of the release APK.

Regular CI includes backup fault injection, rollback recovery, input limits and import validation. These tests use temporary directories and mocked Android file and preference APIs, not device data. Run `./gradlew :app:testReleaseUnitTest --tests '*Backup*'` to check backups alone. Device checks are still required for document pickers, Activity recreation and physical storage.

Release builds enable R8 optimization, obfuscation and resource shrinking. CI verifies actual app class renaming and retains the unsigned APK for seven days. Privately archive `app/build/outputs/mapping/release/mapping.txt` with its matching APK digest for Retrace.

Official APKs from 0.3.3 onward use a new signing certificate. It replaces the certificate used by 3.2.1, so Android cannot upgrade a 3.2.1 or older install in place: keep your `.integapp` packages, export data where the integrated app supports it, uninstall the old IntegApp, install the new build, and import the packages again. Uninstalling removes IntegApp's local data, including settings and installed integrated apps.

The current certificate fingerprint (SHA-256 of the DER certificate) is:

```text
5F:63:F3:D2:A5:90:3F:6F:F1:01:33:B6:2F:D0:6A:76:4D:58:42:08:45:9B:2F:C4:45:3B:88:C4:43:3B:B6:70
```

For an official build, use the private PKCS #12 keystore with the `integapp-release` entry. Set `INTEGAPP_SIGNING_PASSWORD` securely in the environment, then build with:

```sh
./gradlew :app:assembleRelease -PintegappSigningKeystore=sign.p12
```

The build checks the private key entry and certificate fingerprint. Only release uses this key. Back up the keystore and password securely. The signed output is `app/build/outputs/apk/release/app-release.apk`. No debug key fallback is used for release.

## Publish a release

Set the displayed `releaseVersion` directly in `app/build.gradle.kts` and increment `versionCode` (0.4.2: 26). The `0.` prefix still marks a prerelease, independent of the Android build type. Check the signed release on [physical devices](DEVICE-REGRESSION.md) before publishing. The publication workflow verifies the application ID, displayed version, debuggable flag and signing certificate.

Use the APK's displayed version in the branch and filename. For example, put the signed `IntegApp-0.4.2-release.apk` on `distribution/v0.4.2`, with its checksum in `.release/SHA256SUMS` and the source commit SHA in `.release/SOURCE`. Write English notes in `.release/NOTES.md` and Simplified Chinese notes in `.release/NOTES-ZH.md`. The workflow combines both notes, uploads `IntegApp.apk` and six app packages, and marks `v0.` versions as prereleases. A subsequent notes edit verifies the tag and compares the existing APK before updating the description.

On the distribution branch, package both languages for each app.

```bash
mkdir -p .release/apps
for lang in en zh; do
  for pair in note:QuickNote text:TextTools counter:Counter; do
    python3 tools/pack.py "examples/starters/$lang/${pair%:*}" ".release/apps/${pair#*:}-$lang.integapp"
  done
done
```

## Android 12 emulator

Use the Android SDK command-line tools to create an AOSP Android 12 (API 31, x86_64) virtual device.

```sh
sdkmanager "emulator" "platform-tools" "system-images;android-31;default;x86_64"
avdmanager create avd -n IntegAndroid12 -k "system-images;android-31;default;x86_64"
emulator -avd IntegAndroid12
```

## Modules

A module is a UTF-8 JSON file up to 64 KiB. Imported modules are initially disabled. Settings lists their targets. When multiple modules are active, the most recently imported module takes precedence for conflicting titles or labels, and widget hiding rules combine. Disable or remove a module to revert its presentation changes. Rules apply to what IntegApp displays and leave the package and its grants intact.

```json
{
  "format": 1,
  "id": "com.example.workspace-style",
  "name": "Workspace styling",
  "host": {
    "homeTitle": "Workspace",
    "hideCatalog": true
  },
  "apps": [
    {
      "id": "com.example.notes",
      "version": "1.0.0",
      "title": "Work notes",
      "labels": { "1": "Recent notes" },
      "hideWidgets": [3]
    }
  ]
}
```

Provide at least one of `host` or `apps`. App rules match the package ID and full version. Widget numbers are one-based and refer to original layout order. App rules apply only to integrated apps that allow debugging. Host rules can change the home title and catalog entry. App rules can add a title, change labels, or hide widgets.

## Source map

- `Packages.kt` validates and installs packages and manages manifests and app data.
- `NativeLayout.kt` streams layout JSON and validates widget references. `RunnerActivity.kt` renders native widgets in a lazy list.
- `ScriptDebugger.kt` handles paused execution and script variables.
- `LanDebugServer.kt` handles the LAN transport. The current app's console and debugging policy govern requests.
