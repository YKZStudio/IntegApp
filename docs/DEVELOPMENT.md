# Development

[简体中文](DEVELOPMENT-ZH.md)

## Build and sign

Use JDK 17 and Android SDK Platform 36. Open the project in Android Studio or run from the repository root.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. The minimum supported version is Android 8.0. See the [package format](PACKAGE-FORMAT.md) for layout and script authoring, and the [user guide](USER-GUIDE.md#software-library) for the catalog schema.

Official APKs since 2.1.0 use the same certificate. To build a compatible update, keep the original keystore private and pass `-PintegappSigningKeystore=/absolute/path/to/key.jks`. The build verifies the signing entry and certificate fingerprint. Without that argument, use your local Android debug keystore for development builds. Version 2.0.0 has a different certificate.

## Publish a release

On branch `distribution/vX.Y.Z`, include the signed `IntegApp-X.Y.Z-debug.apk`, its checksum in `.release/SHA256SUMS`, and the source commit SHA in `.release/SOURCE`. Write English notes in `.release/NOTES.md` and Simplified Chinese notes in `.release/NOTES-ZH.md`. The release workflow combines both into the GitHub description and uploads the APK as `IntegApp.apk`, which is the file the README download button points to. A subsequent notes edit verifies the tag and compares the existing APK before updating the description.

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
