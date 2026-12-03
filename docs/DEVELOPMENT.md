# Development

[简体中文](DEVELOPMENT-ZH.md)

## Build and sign

Use JDK 17 and Android SDK Platform 36. Open the project in Android Studio or run from the repository root.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. The minimum supported version is Android 8.0. See the [package format](PACKAGE-FORMAT.md) for layout and script authoring, and the [user guide](USER-GUIDE.md#software-library) for the catalog schema.

Official APKs from 3.2.1 onward use a new signing certificate because the previous signing key was lost. Android requires users of 3.2.0 or earlier to uninstall the old version before installing 3.2.1. Uninstalling removes IntegApp's local data.

For an official build, use the private PKCS #12 keystore with the `integapp-release` entry. Set `INTEGAPP_SIGNING_PASSWORD` securely in the environment, then build with:

```sh
./gradlew :app:assembleDebug -PintegappSigningKeystore=/absolute/path/to/IntegApp-release-signing.p12
```

The build checks the signing entry and certificate fingerprint. Keep the keystore and its password in secure backups for future releases. A build without the keystore argument uses your local Android debug key.

## Publish a release

Set the three-part base version in `app/build.gradle.kts` and increase Android's `versionCode` for each published APK. Test builds prepend `0.` and omit a zero patch component. For example, `3.2.0` becomes `0.3.2` and `3.2.1` becomes `0.3.2.1`.

Use the APK's displayed version in the branch and filename. For example, put the signed `IntegApp-0.3.2.1-debug.apk` on `distribution/v0.3.2.1`, with its checksum in `.release/SHA256SUMS` and the source commit SHA in `.release/SOURCE`. Write English notes in `.release/NOTES.md` and Simplified Chinese notes in `.release/NOTES-ZH.md`. The workflow combines both notes, uploads `IntegApp.apk`, and marks `v0.` versions as prereleases. A subsequent notes edit verifies the tag and compares the existing APK before updating the description.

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
