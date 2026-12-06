> **Test build.** 0.3.3.1 is still on the `0.` line and is published as a prerelease. Expect rough edges; please report them on the issue tracker.

> **Signing certificate.** 0.3.3 and later are signed with the key introduced in 0.3.3 (fingerprint below). Upgrading from 3.2.1 or earlier still requires uninstalling the old version; upgrading from 0.3.3 installs in place and keeps your data.

## What changed

- Switching tabs in the dock no longer jumps between frames. The selected pill tweens its container and content colours, the label grows out of the icon, the icon scales slightly, and the padding no longer changes with selection, so the only motion is the capsule stretching to its new width.
- Page switches drop the 30 ms entry delay and shorten the horizontal travel, so the transition starts on the frame of the tap instead of pausing first.
- Fixed page titles and card headings rendering black on the dark background: the root of the theme now provides the page colour and the default content colour. Text that does not set a colour no longer disappears in dark mode.
- Window backgrounds now match the palettes, so cold starts and dark-mode switches no longer flash the old purple-tinted background.

Certificate fingerprint (SHA-256):

```text
5F:63:F3:D2:A5:90:3F:6F:F1:01:33:B6:2F:D0:6A:76:4D:58:42:08:45:9B:2F:C4:45:3B:88:C4:43:3B:B6:70
```

Requires Android 8.0 or newer.
