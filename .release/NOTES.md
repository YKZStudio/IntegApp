> **Test build.** 0.3.3 is still on the `0.` line and is published as a prerelease. Expect rough edges; please report them on the issue tracker.

> **New signing certificate.** This APK is signed with a new key, so Android cannot upgrade a 3.2.1 or older install in place. Keep your `.integapp` packages, export data from integrated apps that support export, uninstall the old IntegApp, install this build, and import the packages again. Uninstalling removes IntegApp's local data, including settings and installed integrated apps.

Certificate fingerprint (SHA-256):

```text
5F:63:F3:D2:A5:90:3F:6F:F1:01:33:B6:2F:D0:6A:76:4D:58:42:08:45:9B:2F:C4:45:3B:88:C4:43:3B:B6:70
```

## What changed

- New interface: paper-and-ink surfaces, hairline cards, a floating navigation capsule, rebuilt app list, app details, catalog, settings and about panels, and monospaced machine text.
- Debug console rebuilt as a collapsible pane pinned to the bottom of every integrated app. It is a weighted column child, so enabling Dynamic debugging always mounts a visible console, and its header reports Idle, Running or Paused.
- Developer logs now record `Console mounted` with the package's debug policy every time an integrated app starts.
- Fixed the header running under the status bar, and the extra page lift when the keyboard opens (insets were applied twice and activities relied on the platform default input mode; both now use safe drawing insets with `adjustResize`).
- Replaced the warm paper tint with a neutral grey-white palette and enlarged the floating navigation dock.
- The About panel now shows the installed launcher icon.
- Test builds are labelled in the app, in Android app info, and on GitHub Releases.

Supports Android 8.0 and newer.
