# Debugging guide

[简体中文](DEBUGGING-ZH.md)

Enable Developer mode and turn on Dynamic debugging. Every integrated app then opens with a collapsible console pinned to the bottom of its activity: the header shows the console state (Idle, Running, or Paused) and the arrow collapses the pane back to a single row. The console keeps its own share of the screen while the app layout scrolls above it. The terminal uses Maple Mono and displays English commands and output. Submit with Enter or the keyboard's Go action. Use the up and down arrow keys on a physical keyboard to browse command history. Values supplied by the app or user appear as entered.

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

The pane is mounted for every integrated app as soon as Dynamic debugging is on. Apps that ship `"debuggable": false` still show the pane, with the header marked as declined and the local and LAN commands refused. Developer logs record `Console mounted` with the package's debug policy each time an integrated app starts, which makes it easy to confirm what the host saw.

## LAN debugging

Run `lan on` from the current app's console. From another device on the same private IPv4 network, run the following command.

```sh
python3 tools/debug_client.py DEVICE_IP PORT TLS_FINGERPRINT
```

Use the values shown on the device and enter the session token when prompted. The client verifies the TLS fingerprint before sending the token. A LAN client can control the current app's script. Open and close the port from the local console. The listener stops when you leave the app.

## App debugging policy

A manifest with `"debuggable": false` disables local debugging, LAN debugging, and app-targeted modules for that package. The app remains usable. To debug your own app, build and install a development copy with `"debuggable": true`, optionally with a separate app ID. For compatibility with existing packages, the default is `true`.
