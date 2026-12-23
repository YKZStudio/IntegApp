# Changelog

[简体中文](CHANGELOG-ZH.md)

## 0.4.2 (26)

- Give every host tab an accessible name and selection state. Improve label contrast on colored cards. Keep the debug button clear of bottom bars, place feedback at the available bottom edge and explain rejected edits above the keyboard.

- Float the debug button and console over the full app without an idle footer. Drag to reposition or preview position and both colors in Developer settings (default: green when available, red when disabled). Scripts run continuously unless paused explicitly.
- Format 2 now supports 87 widget types, including nested containers, conditional styling, adaptive navigation, forms, charts, drawing and offline audio/video. Try Trailbook and Quiet.
- Review changes and author key fingerprints, update in place or explicitly downgrade, approve added permissions individually, and preserve saved data, valid grants, options and shortcuts. Migrations support rollback and restart recovery.
- Add JSON, arrays, bounded loops and separately granted HTTPS requests. The runner and debugger share budgets and conflict checks.
- Localize a single package. Add switches, checkboxes, radio options, dropdowns, sliders, progress bars, cards, dividers, lists, grids, dialogs, pages, bottom navigation, date/time pickers and Markdown.
- Browse categories, filters, authors, screenshots and history; refresh catalogs, verify official signatures, review submissions locally and distribute modules. Catalog downloads require SHA-256.
- Invalidate old editors and cached icons on update. Verify ZIP entry CRCs. Bound compiler, Gradle and test resources and default to one worker.

## 0.4.1

- Keep action buttons in place by showing progress and results at the bottom of the runner.
- Offer Quick note, Text tools and Counter as separate English and Chinese `.integapp` downloads. Installed apps and data remain available.
- Add GitHub project and Support development buttons with icons in About. Copy the TRON and GasFree addresses separately.

## 0.4

- Install Quick note, Text tools and Counter offline from Apps without granting permissions.
- Back up saved key/value data and the software catalog from Settings. Review IDs, versions and selections before restoring. Optional full backups add packages, options, downloads, in-app grants and modules.
- Added 13 format-2 text, decimal arithmetic and conditional operations with packager validation. Skipped breakpoints no longer disable stepping in the next script. Continuous debugging copies fewer variables.
- Android version code 22. Ship non-debuggable release APKs with R8 optimization, obfuscation and resource shrinking, check publishing certificates, run Python, JVM, lint and packaging checks in CI and follow a [physical device checklist](docs/DEVICE-REGRESSION.md).

## 0.3.3.3

- Toggling touch indicators, pointer location or redraw highlights now preserves the current page and its inputs.
- Clean up temporary files when installation is cancelled, the review screen is closed or installation fails. Refresh the app list off the main thread after uninstalling.
- Avoid splitting emoji when truncating long text. Script status remains visible after a console run even if the associated widget is hidden.
- Validate catalog port numbers. The packager now rejects invalid download URLs, duplicate JSON keys and script operation names with extra whitespace.
- Fixed a crash when rendering an icon for an empty name. The repository link now shows a message when no browser is available.

## 0.3.3.1

- The dock no longer jumps between frames when switching tabs: the selected pill tweens its colour, content colour, and icon scale, the label grows out of the icon, padding no longer changes with selection, and the capsule simply stretches to its new width once.
- Page switches drop the 30 ms entry delay and shorten the horizontal travel, so the transition starts on the frame of the tap.
- Fixed text that does not set an explicit colour (page titles and list headings) rendering black on the dark background: the theme root now provides the page colour and default content colour.
- Window backgrounds now match the palettes, so cold starts and dark-mode switches no longer flash the old purple-tinted background.

## 0.3.3

- Redesigned the interface: paper-and-ink surfaces with hairline cards, a floating navigation capsule, a new app list, rebuilt app details, catalog, settings, and about panels, and a monospaced metadata voice.
- Rebuilt the debug console as a collapsible pane pinned to the bottom of every integrated app. It is now a weighted column child, so enabling Dynamic debugging always produces a visible console instead of a pane that could be measured away; the header reports Idle, Running, or Paused, and developer logs record `Console mounted` for each launch.
- Added `ConsolePolicy` and version-name unit tests that lock both behaviours down.
- Official APK now uses a new signing certificate (fingerprint in the development guide). Upgrading from 3.2.1 or earlier requires uninstalling the old version, which removes IntegApp's local data.
- Fixed the header running under the status bar, and the extra page lift when the keyboard opens (insets were applied twice and activities relied on the platform default input mode; both now use safe drawing insets with `adjustResize`).
- Replaced the warm paper tint with a neutral grey-white palette and enlarged the floating navigation dock.
- The About panel now shows the installed launcher icon.
- Test builds continue to use the `0.` version line, are labelled as test builds in the app, in Android app info, and on GitHub Releases, and are published as prereleases.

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
