# Physical device checklist

[简体中文](DEVICE-REGRESSION-ZH.md) · [Build and sign](DEVELOPMENT.md) · [User guide](USER-GUIDE.md)

Copy this checklist per candidate APK and device. Use the signed **release** candidate, not debug builds, an emulator or CI results. Aim for Android 8–10, 12, 13+ and 16, with gestures and three-button navigation. Use a test device and disposable data for removal scenarios.

- Date / tester / device / ROM / API / navigation / locale: ________
- Source SHA / APK SHA-256 / certificate / version name and code / CI link: ________
- Install path (clean / same-key upgrade from 0.4) / evidence: ________

| ID | Exercise | Expected | Result / issue |
| --- | --- | --- | --- |
| R01 | `apksigner verify --print-certs`, `apkanalyzer manifest debuggable`, clean install, launch offline | Official fingerprint, false, 0.4.1 (24), no prompts, import button and empty list | Pending |
| R02 | Save data, grants and theme in 0.4, then `adb install -r IntegApp.apk` | Same-key upgrade keeps apps, data, grants and theme | Pending |
| R03 | Offline, cancel once, then import all three downloaded packages; remove and reinstall one | No downloads, permissions, leftovers or duplicate IDs; clean reinstall | Pending |
| R04 | Save `雪😀` in Quick note, edit and reload; rotate, restart, open shortcut | Saved text returns on reload and restart; rotation retains draft, keyboard fits | Pending |
| R05 | Trim `  A😀  ` in Text tools; increment blank Counter, decrement, enter abc, increment and reopen | Source preserved, A😀 has length 2; count 1→0, error does not commit | Pending |
| R06 | Import test catalog, export ZIP, edit note; cancel restore then restore only the note | Cancel keeps edits, confirm restores old text; other data, grants and catalog unchanged | Pending |
| R07 | On another device restore only catalog, install apps, revisit ZIP; include a different version | Missing apps skipped, version mismatches unchecked, catalog merged, data readable without automatic grants | Pending |
| R08 | Open corrupt, truncated, oversized or future ZIPs, cancel picker, rotate review | Error or clean cancel without writes; rotation does not submit twice | Pending |
| R09 | Local package and HTTPS catalog: decline license, cancel, fail checksum, retry | No partial installation, success after confirmation, searchable app, shortcut disabled on removal | Pending |
| R10 | Toggle camera, notification and file grants in a test app; deny system grant or cancel picker | Denial blocks action, grant works, revocation immediate, apps isolated | Pending |
| R11 | Switch languages and themes, enlarge text, rotate, background, back and change tabs | Scrollable, legible, no missing input or navigation overlap | Pending |
| R12 | Tap Version seven times in Settings (once if already enabled), enable debugging; step Counter, skip a breakpoint, try Quick note, turn debugging off | New ops step, next run still pauses, note denies debugging, pane closes | Pending |
| R13 | Disable or remove a module; check missing Shizuku, Dhizuku and Root | UI restored, unavailable services indicated, no crash or automatic grant | Pending |
| R14 | Full backup with license, options, downloads, grants, empty app and mixed module states; restore offline on a fresh device | Nothing preselected; license required; packages, options, resources, data and module order/states intact; grants opt-in, system access separate | Pending |
| R15 | Restore to changed package with same ID; corrupt resource; cancel full restore; check R8 widget labels and service connections | No package overwrite or cross-package grants; no leftovers on error/cancel; readable widget labels and working services | Pending |
| R16 | Start with 8191 `a` characters and `尾`; insert `B` at start and middle without a selection, paste over limit, save, reload and inspect both backups. Separately replace two `a` characters with 😀 | Warning, original text identical including final character; equal-length replacement succeeds | Pending |
| R17 | Save OLD, move the cursor, edit to NEW without saving. Return via Recents, shortcut and notification. Open another app, remove and reinstall the first | Cursor movement keeps save confirmation; editing clears it even on reentry. Same live task keeps NEW, explicit reload shows OLD; tasks isolated, obsolete task cannot access reinstall | Pending |
| R18 | Start text export, recreate runner while picker is open, select a file; separately cancel | Exports original snapshot; missing snapshot reports an error instead of writing empty text; cancel does not write | Pending |
| R19 | Check license and options for A, rotate, allow background process death, import B. Deselect all on data review and select one on full review, rotating each | Same plan retains choices, B inherits nothing, no automatic restore, new previews start with defaults | Pending |
| R20 | With 20 modules select a new module, catalog and app for restore; deselect modules and retry. Also export modules alone | Overflow before any writes; selection adjustable; modules-only export reports count | Pending |

Record pass, fail, blocked or N/A with reason. Attach steps, expected/actual result and redacted logs or screenshots for failures. Review all required cases before publishing. Fix and retest upgrade, data, permission, crash or signing failures. Never report untested cases as passed.
| R18 | Alternate +1, −1 and reset rapidly, repeat with console open | Progress and result appear at the bottom, button positions remain stable | Pending |
| R19 | Open the project and support dialog in About, copy each address | Correct repository and exact address for each label | Pending |
