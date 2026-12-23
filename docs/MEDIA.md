# Offline media, sketching and rich text

[简体中文](MEDIA-ZH.md) · [Native widgets](WIDGETS.md) · [Package format](PACKAGE-FORMAT.md)

Format 2 example: put a video at `data/clips/demo.mp4` and a recording at `data/voice/intro.mp3` inside the package. The widget paths omit `data/`. The example needs no runtime permissions.

```json
{
  "widgets": [
    {"type":"video", "label":{"default":"Demo", "zh":"演示"}, "path":"clips/demo.mp4"},
    {"type":"audio", "label":"Introduction", "path":"voice/intro.mp3"},
    {"type":"drawingPad", "label":"Sketch a route"},
    {"type":"htmlText", "label":"Tip", "text":{"default":"<b>Start</b> here.<br>Draw a line.", "zh":"<b>起点</b>在这里。<br>画一条线。"}},
    {"type":"input", "id":"draft", "label":"Edit", "initial":"<i>North</i>"},
    {"type":"htmlText", "label":"Preview", "source":"draft"}
  ]
}
```

Each widget needs a `label` (plain string or translations, up to 240 UTF-16 units). None of these widgets is a field or requires a script.

## Playback

| Widget | Accepted local files |
| --- | --- |
| `video` | `.mp4` with an MP4 file-type header and a video track. H.264 with AAC is recommended. Each reported dimension must be 1–2,048 pixels and the frame at most 2,097,152 pixels (includes 1080p). |
| `audio` | `.m4a` (MP4 audio), `.mp3` (MPEG Layer III), `.aac` (ADTS), `.wav` (RIFF/WAVE), `.ogg` (Vorbis or Opus), `.flac` (native FLAC). Requires an audio track and no video track. |

- `path` is a relative package path, at most 190 characters. Each slash-separated segment starts with an ASCII letter or digit and contains up to 64 letters, digits, `_`, `-` or `.` in total. No absolute paths, traversal, URI schemes, streams or playlists. An already installed download at that path takes precedence over packaged data. The widget never downloads a missing file.
- Playback requires both an allowed extension and matching signature. The probe reads at most two 64-byte windows, seeking past an optional ID3v2 tag on MP3 or AAC. It passes the same open file descriptor to Android `MediaPlayer` for asynchronous preparation. Codec support depends on the device. Unavailable, mismatched or unsupported files show a localized retry message.
- Tap **Play** to start, or cancel while preparing. Only one player is active at a time. Leaving the foreground pauses playback or cancels preparation. Returning does not start playback. Leaving the visible layout, losing the video surface or finishing playback releases the player; the next play starts at the beginning.

## Drawing pad

Tap to add a dot or drag to draw a stroke. **Undo** removes the last stroke; **Clear** removes all strokes. A pad holds up to 2,048 sampled points (8 KiB of coordinates), scaled with the canvas. At the limit undo or clear to continue. Only local UI state is kept, not a file, field or saved package value. No additional parameters are needed.

## Native rich text

`htmlText` takes exactly one of `text` (localized multiline string, at most 8,192 UTF-16 units per translation) or `source` (an existing field ID). Editing that field updates the preview. This is a formatting subset rendered as Compose text, not a browser:

- `b`, `strong`, `i`, `em`, `u`, `s`, `del`, `code`, `h1`–`h3`, `p`, `div`, `li` (bullets), `br`, literal newlines, the entities `amp`, `lt`, `gt`, `quot`, `apos`, `nbsp`, and numeric character references. A maximum of 16 nested styles and 256 style spans are applied.
- Attributes are ignored. Links show their text only. Images, CSS, scripts and embedded resources are not activated. No URL or file is opened. Unsupported tags are not a way to embed other views. Use `&lt;` and `&gt;` to show literal tags.
