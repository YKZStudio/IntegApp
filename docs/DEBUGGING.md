# Debugging guide

[简体中文](DEBUGGING-ZH.md)

Enable Developer mode and turn on **Dynamic debugging**. Open an integrated app. The console starts closed. Tap the floating `debug` button (translucent green at bottom left by default) to open it. Tap the same button or press Back to close it before navigating back through app pages. If the keyboard handles Back first, press Back again. Closing the console keeps its output, command history, unfinished command and debugger state in the current session.

**Position and colors:** Go to Developer → Debug button position and colors. Preview the horizontal and vertical sliders (0% is left/top, 100% right/bottom). Select each state color using the picker or `#RRGGBB`. Apply the outer dialog to save changes or reset to defaults. Cancel discards the draft. These preferences apply to all integrated apps independently of the theme.

Drag an available button while the console is closed. Releasing saves its relative position. Rotation, the keyboard, fixed bottom bars and the console constrain its travel without changing the saved percentages. Progress and operation messages sit at the lowest free edge beside or above the button. The integrated app fills the safe window without reserving a footer for debugging or status.

Scripts run continuously by default. To step through a script, enter `pause` **before** triggering it, then use `next` to step or `continue` to resume. If a script pauses while the console is closed, the app shows its paused status as an overlay. Reopen the console to continue.

The console overlays the bottom of the app. Close it to reach controls underneath. The terminal uses Maple Mono for English commands and output. Submit with Enter or the keyboard's Go action. Use the up and down arrow keys on a physical keyboard to browse command history. Values supplied by the app or user appear as entered.

| Command | Use |
| --- | --- |
| `help` | List commands |
| `app` | Show the current app's ID, version, and package format |
| `widgets` | List widgets in layout order |
| `scripts` / `script ID` | List scripts or inspect a script's instructions |
| `run ID` | Run a script declared by the current app |
| `status` / `vars` | Show execution status or paused variables |
| `get FIELD` / `set FIELD VALUE` | Read or change a paused field. Values can contain spaces |
| `next` / `continue` / `pause` | Step, resume, or pause before the next instruction |
| `break N` | Run until instruction N. Breakpoints in skipped instructions do not trigger |
| `stop` | Stop the script and discard writes staged by this run |
| `clear` | Clear the local console |
| `lan on` / `lan status` / `lan off` | Open, inspect, or close the LAN port on the current device |

## Console availability

A disabled `debug` button (translucent red by default) ignores taps and drags. This applies when the package declares `"debuggable": false` or no native layout is available. There is no console input or local or LAN debugging in this state. `Console mounted` in the developer log records the package setting, not a grant of access.

Turning off Dynamic debugging hides both the button and the console, stops the debug run and closes the LAN port. Turning it back on starts with the console closed and continuous execution.

## LAN debugging

Run `lan on` from the current app's console. From another device on the same private IPv4 network, run the following command.

```sh
python3 tools/debug_client.py DEVICE_IP PORT TLS_FINGERPRINT
```

Use the values shown on the device and enter the session token when prompted. The client verifies the TLS fingerprint before sending the token. A LAN client can control the current app's script, but only the device console can issue `lan` commands. Showing or hiding the console does not start or stop the listener. Use `lan off` to close it; the listener also stops when you leave the app or turn off Dynamic debugging.

## App debugging policy

A manifest with `"debuggable": false` disables local debugging, LAN debugging, and app-targeted modules for that package. The app remains usable. To debug your own app, build and install a development copy with `"debuggable": true`, optionally with a separate app ID. For compatibility with existing packages, the default is `true`.
