# Scripts in IntegApp 0.4.2

[中文](SCRIPTS-ZH.md) · [Format 2 and earlier operations](PACKAGE-FORMAT.md) · [Debugger](DEBUGGING.md)

Scripts are named arrays of declarative instructions, not JavaScript. Put `"scripts":"logic.json"` in the layout and attach a button such as `{"type":"button","label":"Add","action":"script.run","script":"sum"}`. The following `logic.json` needs five layout fields: `items`, `count`, `i`, `item`, `total`. It adds three numbers offline and saves `10`.

```json
{
  "scripts": {
    "sum": [
      {"op":"json.get","value":"{\"values\":[2,3,5]}","key":"values","target":"items"},
      {"op":"array.length","value":{"field":"items"},"target":"count"},
      {"op":"field.set","value":"0","target":"i"},
      {"op":"field.set","value":"0","target":"total"},
      {"op":"loop.repeat","count":{"field":"count"},"steps":3},
      {"op":"array.get","value":{"field":"items"},"index":{"field":"i"},"target":"item"},
      {"op":"math.add","value":{"field":"total"},"other":{"field":"item"},"target":"total"},
      {"op":"math.add","value":{"field":"i"},"other":"1","target":"i"},
      {"op":"data.put","key":"sum","value":{"field":"total"}},
      {"op":"status","value":{"default":"Sum saved","zh":"合计已保存","zh-CN":"总和已保存"}}
    ]
  }
}
```

## Values and limits

- `value`, `other`, `url`, `body`, `count` and `index` accept a string, a localized string map with mandatory `default`, or exactly `{"field":"id"}`. The layout locale selects a variant at load time, preferring a matching tag, then less specific language variants, then `default`. All translations are checked. Identifiers and operation names are not translated. Only `count` and `index` also accept JSON integer literals; their string forms require 1–3 ASCII digits.
- Use a UTF-8 script file up to 128 KiB, 1–48 scripts and 1–64 source instructions per script. Each field or literal holds up to 8,192 UTF-16 units; status uses the first 400. New JSON and HTTPS operations fail rather than truncate an oversized result. Source and target can be the same field.
- Each run executes at most 1,024 instructions, including loop iterations. A failed instruction, a stop before commit or a concurrent storage write conflicting with the script's changes discards the pending local changes. The runner and debugger use the same snapshot/commit checks; neither holds a storage lock while waiting for the network. A request already sent to a server cannot be rolled back.

## Objects and arrays

Fields contain **text**. Start an object with `"{}"` or an array with `"[]"`. Each operation reads JSON from `value` and writes text to `target`. Getters return strings without quotes, numbers and booleans as text, nested containers as JSON, and `null` as empty text. Mutators insert `other` as a **string**, escaping it automatically. They do not parse `other` as another document.

| Operation | Additional arguments and result |
| --- | --- |
| `json.get` | Literal `key` (1–80 UTF-16 units); missing key returns empty text. |
| `json.set` | `key`, `other`: add or replace a member and return the object. |
| `json.keys` | Return the sorted keys as a JSON array. |
| `array.length` | Return the number of elements. |
| `array.get` | `index`: read an existing zero-based position. |
| `array.set` | `index`, `other`: replace an existing element and return the array. |
| `array.append` | `other`: append one string and return the array. |

Use well-formed JSON with unique keys, up to 16 levels and up to 512 members per object or array. Numeric tokens are limited to 128 characters and decimal scale −128…128. A wrong container type, invalid index or malformed JSON stops the script.

## Bounded repetition

`loop.repeat` reads `count` once (0–64), then executes the next `steps` source instructions that many times. `steps` must be a positive JSON integer within the script. Zero iterations skip the body. Loops cannot nest. A condition may skip an entire loop or skip the remainder of the current iteration, but cannot jump into or out of a body. The debugger keeps original line numbers and shows the iteration. During a loop, `break N` can also target the same or an earlier body line if another iteration remains.

## HTTPS

Declare `"permissions":["https"]` in the manifest and enable the permission in the installed app's details. Declaration is checked when loading the script; the live grant is checked before each request and before returning its response, including in the debugger. No other operations need this permission. For example, add these instructions to a script with `items` and `total` fields, replacing the example addresses with your API:

```json
[
  {"op":"https.get","url":"https://example.org/items","target":"items"},
  {"op":"json.set","value":"{}","key":"sum","other":{"field":"total"},"target":"total"},
  {"op":"https.post","url":"https://example.org/results","body":{"field":"total"},"target":"total"}
]
```

Each run allows four requests, including repeats. URLs require HTTPS, a host and at most 2,048 UTF-16 units; no embedded credentials, fragments or redirects. GET has no body. POST sends `body` as UTF-8 with `Content-Type: application/json; charset=utf-8` (8 KiB max); construct the JSON before sending. Scripts cannot specify headers. Only 2xx responses are accepted. Responses must be UTF-8, at most 32 KiB **and** 8,192 UTF-16 units, even without `Content-Length`. Connect and read timeouts are 5 seconds each; the runner also checks a 12-second elapsed budget between reads. A stop may wait for a blocking call to return.
