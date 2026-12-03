# Changelog

[简体中文](CHANGELOG-ZH.md)

## 0.3.2.1

- Added the `0.` prefix for test builds and omit the final component when it is zero.
- Marked test builds in Android settings and GitHub Releases.

## 3.2.1

- Switched the official APK to a new signing certificate after the previous key was lost. Upgrading from 3.2.0 or earlier requires uninstalling the old version, which removes IntegApp's local data.
- Redrew the launcher and default shortcut icon as a scalable rounded square.
- GitHub releases now require English and Simplified Chinese release notes.

## 3.2.0

- Removed layout-specific file size, widget count, text length, and label length limits. Long layouts render native widgets as they enter the viewport.
- Shortened the README and added download and repository badges. Documentation defaults to English, with matching Simplified Chinese files ending in `-ZH`.

## 3.1.0

- Added a compact in-app console with syntax highlighting, command history, and Maple Mono.
- Added commands to inspect scripts and widgets, run declared scripts, and read or change paused variables.
- Added the `debuggable: false` package policy for debugging and app-targeted modules.
- Added modules for host and integrated app customization, and an About panel in Settings.
- Renamed the blue preset to Coastal Blue and removed simulated secondary displays.

## 3.0.0

- Added in-app script stepping, drawing and touch diagnostics, and LAN debugging with a session token.
