# Physical device checklist

[简体中文](DEVICE-REGRESSION-ZH.md) · [Build and sign](DEVELOPMENT.md) · [User guide](USER-GUIDE.md)

Copy this checklist per candidate APK and device. Use the signed **release** candidate, not debug builds, an emulator or CI results. Aim for Android 8–10, 12, 13+ and 16, with gestures and three-button navigation. Use a test device and disposable data for removal scenarios.

- Date / tester / device / ROM / API / navigation / locale: ________
- Source SHA / APK SHA-256 / certificate / version name and code / CI link: ________
- Install path (clean / same-key upgrade from 0.3.3.3) / evidence: ________

| ID | Exercise | Expected | Result / issue |
| --- | --- | --- | --- |
| R01 | `apksigner verify --print-certs`, `apkanalyzer manifest debuggable`, clean install, launch offline | Official fingerprint, false, 0.4 (22), no prompts, built-ins visible | Pending |
| R02 | Save data, grants and theme in 0.3.3.3, then `adb install -r IntegApp.apk` | Same-key upgrade keeps apps, data, grants and theme | Pending |
| R03 | Offline, cancel once, then install all three built-ins; remove and reinstall one | No downloads, permissions, leftovers or duplicate IDs; clean reinstall | Pending |
| R04 | Save `雪😀` in Quick note, edit and reload; rotate, restart, open shortcut | Saved text returns on reload and restart; rotation retains draft, keyboard fits | Pending |
| R05 | Trim `  A😀  ` in Text tools; increment blank Counter, decrement, enter abc, increment and reopen | Source preserved, A😀 has length 2; count 1→0, error does not commit | Pending |
| R06 | Import test catalog, export ZIP, edit note; cancel restore then restore only the note | Cancel keeps edits, confirm restores old text; other data, grants and catalog unchanged | Pending |
| R07 | On another device restore only catalog, install apps, revisit ZIP; include a different version | Missing apps skipped, version mismatches unchecked, catalog merged, data readable without automatic grants | Pending |
| R08 | Open corrupt, truncated, oversized or future ZIPs, cancel picker, rotate review | Error or clean cancel without writes; rotation does not submit twice | Pending |
| R09 | Local package and HTTPS catalog: decline license, cancel, fail checksum, retry | No partial installation, success after confirmation, searchable app, shortcut disabled on removal | Pending |
| R10 | Toggle camera, notification and file grants in a test app; deny system grant or cancel picker | Denial blocks action, grant works, revocation immediate, apps isolated | Pending |
| R11 | Switch languages and themes, enlarge text, rotate, background, back and change tabs | Scrollable, legible, no missing input or navigation overlap | Pending |
| R12 | Tap version seven times, enable debugging; step Counter, skip a breakpoint, try Quick note, turn debugging off | New ops step, next run still pauses, note denies debugging, pane closes | Pending |
| R13 | Disable or remove a module; check missing Shizuku, Dhizuku and Root | UI restored, unavailable services indicated, no crash or automatic grant | Pending |
| R14 | Full backup with license, options, downloads, grants, empty app and mixed module states; restore offline on a fresh device | Nothing preselected; license required; packages, options, resources, data and module order/states intact; grants opt-in, system access separate | Pending |
| R15 | Restore to changed package with same ID; corrupt resource; cancel full restore; check R8 widget labels and service connections | No package overwrite or cross-package grants; no leftovers on error/cancel; readable widget labels and working services | Pending |

Record pass, fail, blocked or N/A with reason. Attach steps, expected/actual result and redacted logs or screenshots for failures. Review all required cases before publishing. Fix and retest upgrade, data, permission, crash or signing failures. Never report untested cases as passed.
