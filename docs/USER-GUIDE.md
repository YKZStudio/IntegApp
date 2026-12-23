# User guide

[简体中文](USER-GUIDE-ZH.md)

## Install and open integrated apps

1. Open the [releases page](https://github.com/YKZStudio/IntegApp/releases) and download `IntegApp.apk` from the current test build's **Assets**. Install it on Android 8.0 or later.
2. Optionally download `QuickNote-en.integapp`, `TextTools-en.integapp` or `Counter-en.integapp` from the same release. Select **Apps → Import app package** and choose the file. Pick one language per app (`-en` English or `-zh` Chinese). Apps installed before upgrading do not need reinstallation. All three work offline without permissions. Tap **Save** in Quick note. Counter saves each button press.
3. Review the package version, permissions, license, download size, and any installation options. Accept the license when the package includes one, then confirm. IntegApp verifies the size and SHA-256 of every selected download before completing the installation. If installation fails, temporary files are cleaned up.
4. Search the list of integrated apps by name or package ID. Tap a card to open the app and use Android Back to leave it. Tap the gear to manage permissions or add a home-screen shortcut. Uninstallation removes the app's local data and disables its shortcuts.

**Update an installed app:** Save your edits, then import a package with the same ID or update from the library. Check versions, fingerprint and changes. An unsigned predecessor requires explicit trust. Still-valid grants are retained; added permissions are individually opt-in. Downgrades need separate confirmation. Migration conflicts and failed checks leave the previous version in place. Restart to recover an interrupted swap. See [Updates and signatures](UPDATES.md).

## File access and system services

- New permissions are off by default and can be set per app. File actions open Android's document picker. The user chooses which UTF-8 text file to read or where to save it. Reading and writing are granted separately. Each document is limited to 8,192 characters.
- Camera preview uses the system camera. Notifications use Android's permission for IntegApp and a separate notification channel per integrated app.
- Shizuku and Dhizuku must already be installed and running. In **Settings → System services**, check their status and grant access to IntegApp. An integrated app also needs its own grant. `shizuku.info` reads the service API version and UID, while `dhizuku.info` reads the service API version and device owner package.
- On a rooted device, turn on **Root** under **System services**. The device's root manager handles the authorization for IntegApp. The integrated app must declare and receive the `root` permission before `root.info` can read the root UID. Turning off the host setting prevents subsequent calls.

## Software Library

Choose **Software Library → Import catalog** and select a local JSON file or enter an HTTPS link. Catalogs merge by item type and ID. Unverified items cannot replace officially verified entries. Search by name, ID, description, author, version or category, and filter by availability, installation status, updates, official verification or modules. **Check for updates** refreshes saved links and compares versions without installing anything. **Review and install** downloads and checks the app package, then shows its license and options. Optional assets download after confirmation.

```json
{
  "format": 1,
  "apps": [
    {
      "id": "com.example.notes",
      "name": "Notes",
      "version": "1.0.0",
      "description": "A local notes example",
      "url": "https://example.com/notes.integapp",
      "sha256": "0000000000000000000000000000000000000000000000000000000000000000"
    }
  ]
}
```

Replace the URL and `sha256` with the actual HTTPS address and 64-digit SHA-256 of the package. Legacy entries without a hash are browse-only. IntegApp checks the digest, app ID and version. Catalogs are limited to 512 KiB and 200 entries. See [Catalogs](CATALOG.md) for categories, authors, screenshots, history, refresh, official signatures, local community review and module distribution.

## Backup and migration (0.4+)

1. Save and close your apps. Choose **Settings → Backup and migration → Create backup**. Pick a location and verify the counts in the confirmation. Keep this unencrypted ZIP private: it may include personal data and catalog URLs. Keep your original packages and old device until you verify the transfer.
2. **Default backup** includes non-empty saved stores and the catalog only. Install trusted matching apps on the other device, or merge the catalog first, install, then reopen the ZIP. Matching versions are preselected; other versions require selection and missing apps are skipped.
3. **Full backup** also includes installed format-2 package files, installation options, downloads, in-app grants and modules in order with their on/off states, even for apps without saved data. Choose **Restore from file**, select missing apps for offline installation and review any licenses. Existing packages and installation options are kept. Merge the catalog and modules separately, replacing matching IDs. Nothing is preselected for full backups. Legacy (format 1) apps contribute only non-empty data, not packages or grants. Restoring that data requires an existing installation with the same ID.
4. Only restore grants from trusted backups. Replacing grants is optional per app and requires a new installation or identical installed package files. Otherwise new apps start without grants and installed apps keep theirs. Android permissions, the host Root switch and Shizuku / Dhizuku access must be configured separately.
5. Check IDs, versions and key counts. **Restore selected items** replaces each selected store completely, including clearing data for empty snapshots. Cancel discards staged files. Catalog and module limits are checked before restore. Each app commits its data and selected grants together. Completed apps and catalog merges are not rolled back as a group; check the reported counts after interruptions.

Limits: 256 apps, 16 MiB of data, 512 keys and 4 MiB per app. Full backups allow 2 GiB uncompressed, 32,768 files and 20 modules. Leave space for both the ZIP and staged files. Host settings, logs, shortcuts and unsaved text are excluded. Do not import this ZIP as an app package. Upgrade 0.3.x in place with the same certificate first.

## Language and appearance

The app follows the device language by default. Settings lets you select English, Simplified Chinese, or follow the device. Other languages use the English UI. Package names, text, and license agreements come from each app author.

Choose system, light, or dark appearance. You can select a preset accent, pick a color from the spectrum, or enter a hex value such as `#123456`. Android 12 and later also support system dynamic colors.

## Developer tools and logs

The Version card at the bottom of Settings shows the version name and build number. Tap it seven times to reveal the Developer tab. Once enabled, tap the card once to open that tab. Drawing diagnostics include touch indicators, pointer location, redraw indicators, layout bounds, and animation scales.

Dynamic debugging floats `debug` over the app without reserving a footer. Tap to open the console; tap again or press Back to close. Drag the available button when closed. In Debug button position and colors, preview and change its position and both colors (default: bottom left, green when available and red when disabled). Scripts run continuously by default. Enter `pause` before triggering a script to step through it, or `help` for commands. Turning off Dynamic debugging hides the button and console. See the [debugging guide](DEBUGGING.md).

Log entries are selectable plain text, newest first. Scroll horizontally to read long lines. Filter by source, app, event category, or search term. Export saves the filtered results and clearing logs asks for confirmation. Up to 120 installation events and 250 debug events are retained. Events are recorded in English. Existing logs and package-supplied strings keep their original language. User input, document paths, notification bodies, and service return values are excluded from logs.

## Modules

In **Settings → Modules**, import a module JSON, review its targets, and enable it. Modules can customize the IntegApp home title and catalog entry, and amend text and visibility for specific versions of eligible integrated apps. See the [module format](DEVELOPMENT.md#modules).
