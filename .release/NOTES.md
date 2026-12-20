**IntegApp 0.4 prerelease** · Android 8.0+ · Build 23

Download `IntegApp.apk` from **Assets**. Check **0.4 (23)** at the bottom of Settings to distinguish this release from earlier candidates (22). Get started offline with Quick note, Text tools or Counter in **Apps → Built-in apps**. No extra permissions required.

- **Backup and migration:** Export saved app data and the software catalog. Full backup also includes format 2 packages, installation options, downloads, in-app grants and modules. Missing apps can be installed offline. Legacy apps contribute only nonempty data. Grants are opt-in on restore; Android permissions stay on the original device. Restoring replaces selected stores. Keep the unencrypted ZIP private.
- **Editing and recovery:** Oversized edits are rejected without losing existing text. Editing a saved field clears its save confirmation. A draft retained across tasks is not a save. Fixed file export snapshots, installation consent isolation and restore selections across rotation. Restore checks merge limits up front and supports per-app recovery of data and grants after interruption.
- **Scripting and debugging:** Format 2 gains 13 operations for text processing, decimal arithmetic, blank and substring checks, and numeric comparisons. Skipping a breakpoint no longer disables stepping for the next script. Tap the Version card to reopen the Developer tab once enabled.
- **Build:** Non-debuggable Android release with R8 optimization, obfuscation and resource shrinking. Added CI and a [device checklist](https://github.com/YKZStudio/IntegApp/blob/v0.4/docs/DEVICE-REGRESSION.md). Device coverage is partial. Test migration, process recreation and module limits with disposable data first.

**Upgrading:** Official builds since 0.3.3 share a certificate. Back up first and install over your current app. For 3.2.1 or earlier, keep your integrated app packages and export any data you can before uninstalling. Uninstalling removes local data.

[User guide](https://github.com/YKZStudio/IntegApp/blob/v0.4/docs/USER-GUIDE.md) · [Script operations](https://github.com/YKZStudio/IntegApp/blob/v0.4/docs/PACKAGE-FORMAT.md) · [Full changes](https://github.com/YKZStudio/IntegApp/compare/v0.3.3.3...v0.4)

`IntegApp.apk` SHA-256: `8a5727e7e9bc8cf7cc5075cbd172c1c0682a5bfbda85e3bf393f7801b3e04af1`
