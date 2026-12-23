# 0.4.2 · Integrated app updates, signing and migration

[简体中文](UPDATES-ZH.md) · [Package format](PACKAGE-FORMAT.md) · [Catalogs](CATALOG.md)

These rules apply to `.integapp` files, not Android APK updates or downgrades. **Save and close your editor first.** Unsaved drafts do not cross revisions.

## Review and commit

- Local imports and catalog downloads share the same installer. A matching ID triggers a version comparison. Higher versions update in place, equal versions reinstall and older versions need an explicit downgrade check. Prefer dotted versions like `1.9.0`, `1.10.0-rc.1`, `1.10.0`. Digit runs compare numerically. A leading `v`, trailing zero components and `+` build metadata do not affect order; prereleases sort below stable versions.
- Review versions, changes, author and fingerprint. Replacing an unsigned installation requires an explicit trust decision. A signed predecessor requires the same signing key even on downgrade. A display name is not a verified identity.
- Additional grants are individually opt-in. Only grants declared by both versions and active at both review and commit survive. Revoked permissions stay off. Android and service permissions are independent. Installation options with matching IDs are prefilled, and licenses need fresh consent.
- Packages, selected downloads, options, grants and data are staged on the same filesystem. The installer reads the latest saved data at commit, migrates and checks the written files, swaps directories and reopens the record. Shortcuts keep their installation ID; old editors are invalidated by a new revision. Failure rolls back; startup recovers interrupted swaps or cleans committed leftovers. This is a single-app local transaction, not a rollback of external effects like network requests.

## Manifest example

```json
{
  "format": 2,
  "id": "com.example.notes",
  "name": {"default":"Notes", "zh":"笔记"},
  "version": "1.1.0",
  "author": "Example Studio",
  "entry": "layout.json",
  "permissions": ["clipboard"],
  "changelog": {"default":"Added tags", "zh":"新增标签，保留正文。"},
  "dataVersion": 2,
  "migrations": [
    {"from":1, "to":2, "rename":{"note":"body"}, "defaults":{"tags":"[]"}},
    {"from":2, "to":1, "rename":{"body":"note"}}
  ]
}
```

Use UTF-8 JSON with unique keys, at most 16 levels of nesting and 512 items per object or array in the manifest. `dataVersion` defaults to 1 (range 1–10000) and is independent of the displayed version. `migrations` accepts up to 64 unique directed steps between adjacent integers. Updates require the complete path in the incoming package. Downgrades consult that package first, then look for missing reverse steps in the installed version. Missing steps, duplicate targets, overwriting unrelated keys or exceeding storage limits abort the update. `rename` moves existing keys simultaneously, including swaps. `defaults` inserts only missing strings; an empty string counts as present. No automatic deletion: `tags` survives the downgrade. Only replacements run migrations; fresh installs start empty. Update layout storage keys and script references too.

`name`, `description` and `changelog` support [localized values](WIDGETS.md) up to 48, 240 and 4096 UTF-16 units, respectively. The changelog may contain newlines. `author` is a single line up to 100 units.

## Sign a package

Use Python 3.10+ and OpenSSL. Generate the key once; **reuse it for subsequent releases**. Store it securely and back it up separately. Keep the key and output outside the package source directory.

```sh
umask 077
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out author.pem
openssl pkey -in author.pem -pubout -outform DER | openssl dgst -sha256
python3 tools/pack.py path/to/project Notes.integapp --sign-key author.pem
```

### Try an update and a downgrade

Build [Update notebook 1.0](../examples/updates/v1/) and [2.0](../examples/updates/v2/) with one test key.

```sh
python3 tools/pack.py examples/updates/v1 Note-1.integapp --sign-key author.pem
python3 tools/pack.py examples/updates/v2 Note-2.integapp --sign-key author.pem
```

Import 1.0, opt in to clipboard access and save `## Hello`. Import 2.0, compare fingerprints, leave file writing off and verify the original note and heading preview. Edit and save again, import 1.0, confirm the downgrade, then check the reverse migration. You can use the separate IntegApp QA host for this exercise.

### Verify the signature

Publish the SHA-256 shown by the second OpenSSL command via a trusted channel. Signing requires a nonempty `author` and 2048–4096 bit RSA key. The tool adds a Base64 DER SubjectPublicKeyInfo as `signingKey` to the packaged manifest, leaving the source intact. Sign UTF-8 `IntegApp-v1\n` followed by one line per regular file in ASCII path order: lowercase SHA-256 of the exact bytes, two spaces, path and LF. Include the modified manifest; exclude only `META-INF/signature.txt`, which holds the Base64 SHA256withRSA signature. The signed manifest binds download sizes and digests.

This authenticates content to a key. Verify the initial fingerprint independently. The catalog official badge and Android release certificate are separate trust decisions. Omit `--sign-key` for legacy unsigned format-2 packages.
