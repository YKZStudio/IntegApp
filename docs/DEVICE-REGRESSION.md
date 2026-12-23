# Physical device checklist

[简体中文](DEVICE-REGRESSION-ZH.md) · [Build and sign](DEVELOPMENT.md) · [User guide](USER-GUIDE.md)

Copy this checklist per candidate APK and device. Use the signed **release** candidate, not debug builds, an emulator or CI results. Aim for Android 8–10, 12, 13+ and 16, with gestures and three-button navigation. Use a test device and disposable data for removal scenarios.

- Date / tester / device / ROM / API / navigation / locale: ________
- Source SHA / APK SHA-256 / certificate / version name and code / CI link: ________
- Install path (clean / same-key upgrade from 0.4 or 0.4.1) / evidence: ________

| ID | Exercise | Expected | Result / issue |
| --- | --- | --- | --- |
| R01 | `apksigner verify --print-certs`, `apkanalyzer manifest debuggable`, clean install, launch offline | Official fingerprint, false, 0.4.2 (26), no prompts, import button and empty list | Pending |
| R02 | Save data, grants and theme in 0.4, 0.4.1 or 0.4.2 (25), then `adb install -r IntegApp.apk` | Same-key upgrade keeps apps, data, grants and theme | Pending |
| R03 | Offline, cancel once, then import all three downloaded packages; remove and reinstall one | No downloads, permissions, leftovers or duplicate IDs; clean reinstall | Pending |
| R04 | Save `雪😀` in Quick note, edit and reload; rotate, restart, open shortcut | Saved text returns on reload and restart; rotation retains draft, keyboard fits | Pending |
| R05 | Trim `  A😀  ` in Text tools; increment blank Counter, decrement, enter abc, increment and reopen | Source preserved, A😀 has length 2; count 1→0, error does not commit | Pending |
| R06 | Import test catalog, export ZIP, edit note; cancel restore then restore only the note | Cancel keeps edits, confirm restores old text; other data, grants and catalog unchanged | Pending |
| R07 | On another device restore only catalog, install apps, revisit ZIP; include a different version | Missing apps skipped, version mismatches unchecked, catalog merged, data readable without automatic grants | Pending |
| R08 | Open corrupt, truncated, oversized or future ZIPs, cancel picker, rotate review | Error or clean cancel without writes; rotation does not submit twice | Pending |
| R09 | Local package and HTTPS catalog: decline license, cancel, fail checksum, retry | No partial installation, success after confirmation, searchable app, shortcut disabled on removal | Pending |
| R10 | Toggle camera, notification and file grants in a test app; deny system grant or cancel picker | Denial blocks action, grant works, revocation immediate, apps isolated | Pending |
| R11 | Switch languages and themes, enlarge text, rotate, background, back and change tabs | Scrollable, legible, no missing input or navigation overlap | Pending |
| R11a | Use TalkBack on each host tab in both languages, with Developer off and on | One localized name per tab, including unselected tabs; only the current destination is selected | Pending |
| R11b | Open Trailbook → Today in light and dark themes | Hiker and Trip each contrast at least 4.5:1 with the card, independently of the badge value | Pending |
| R12 | Tap Version seven times in Settings (once if already enabled) and enable Dynamic debugging. Run Counter, tap `debug`, enter `pause`, step and skip a breakpoint. Try Quick note, then turn debugging off and on | Default bottom-left translucent green `debug` starts closed. First run completes; after `pause`, new ops step and the run after a skipped breakpoint pauses. Quick note has only an inert translucent red `debug`. Off hides both controls; re-enabling starts closed in continuous mode | Pending |
| R12a | In a multi-page app, try TalkBack, large text, landscape and the on-screen keyboard. While paused, type without submitting, toggle `debug`, recall history with ↑/↓, then press Back after dismissing the keyboard | Accessible action/status, disabled state announced, button and prompt reachable, widgets scroll. Output, history, draft and pause survive toggles without duplicate pauses. Back closes the console before navigating pages | Pending |
| R12b | On a private LAN, open `lan on` locally, toggle the console, try `lan status` remotely, then leave the app; repeat and turn off debugging | Toggle never opens or closes the port. Only the local console manages it; leaving or disabling closes it. A disabled app never starts a listener | Pending |
| R12c | Compare Trailbook navigation with debugging on/off, drag to top right, rotate, open IME, toggle console, customize both colors and restart. Test Quiet, cancel edits and reset | All five tabs remain readable and tappable at the default position; no reserved footer or layout shift; drag does not open console, badge stays reachable, settings persist. Disabled badge ignores taps and drags without triggering the app underneath | Pending |
| R13 | Disable or remove a module; check missing Shizuku, Dhizuku and Root | UI restored, unavailable services indicated, no crash or automatic grant | Pending |
| R14 | Full backup with license, options, downloads, grants, empty app and mixed module states; restore offline on a fresh device | Nothing preselected; license required; packages, options, resources, data and module order/states intact; grants opt-in, system access separate | Pending |
| R15 | Restore to changed package with same ID; corrupt resource; cancel full restore; check R8 widget labels and service connections | No package overwrite or cross-package grants; no leftovers on error/cancel; readable widget labels and working services | Pending |
| R16 | Start with 8191 `a` characters and `尾`; insert `B` at start and middle without a selection, paste over limit, save, reload and inspect both backups. Separately replace two `a` characters with 😀 | Reason visible above the IME without scrolling or moving the cursor, original text identical including final character; equal-length replacement succeeds | Pending |
| R17 | Save OLD, move the cursor, edit to NEW without saving. Return via Recents, shortcut and notification. Open another app, remove and reinstall the first | Cursor movement keeps save confirmation; editing clears it even on reentry. Same live task keeps NEW, explicit reload shows OLD; tasks isolated, obsolete task cannot access reinstall | Pending |
| R18 | Start text export, recreate runner while picker is open, select a file; separately cancel | Exports original snapshot; missing snapshot reports an error instead of writing empty text; cancel does not write | Pending |
| R19 | Check license and options for A, rotate, allow background process death, import B. Deselect all on data review and select one on full review, rotating each | Same plan retains choices, B inherits nothing, no automatic restore, new previews start with defaults | Pending |
| R20 | With 20 modules select a new module, catalog and app for restore; deselect modules and retry. Also export modules alone | Overflow before any writes; selection adjustable; modules-only export reports count | Pending |
| R21 | Alternate +1, −1 and reset rapidly, repeat with badge at bottom left, center, top right and console open | Progress and result sit at the available bottom edge beside or above the badge, button positions remain stable | Pending |
| R22 | Open the project and support dialog in About, copy each address | Correct repository and exact address for each label | Pending |
| R23 | Save a note, grant access, pin, update, try a wrong signer, then downgrade | Data migrates, shortcut works, new grants off, wrong key blocked, downgrade opt-in | Pending |
| R24 | Cause a migration collision, interrupt downloads, kill process during swap | Restart retains a coherent app, data and grants | Pending |
| R25 | Import Pocket garden, change locale, rotate, switch pages, set water/date/time, edit seeds and preview notes | Interactive widgets, navigation, back stack and persisted values work | Pending |
| R26 | Step through JSON and loops; revoke HTTPS and test a timeout, redirect and large response | Stable line numbers, no data commits on error, no requests without grants | Pending |
| R27 | Refresh, filter, preview screenshots, spoof a badge and hash, review a submission, install a module | Good feed preserved, bad files blocked, module starts disabled | Pending |

Record pass, fail, blocked or N/A with reason. Attach steps, expected/actual result and redacted logs or screenshots for failures. Review all required cases before publishing. Fix and retest upgrade, data, permission, crash or signing failures. Never report untested cases as passed.
