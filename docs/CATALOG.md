# Software Library · IntegApp 0.4.2

[简体中文](CATALOG-ZH.md) · [Package format](PACKAGE-FORMAT.md) · [Modules](DEVELOPMENT.md#modules)

## Browse, check and review

1. Open **Software Library → Import catalog**. A local JSON file is a one-time import. Importing a link also saves its original HTTPS URL on this device. Only import catalogs you trust: an explicit import can replace entries with the same type and ID.
2. Search names, IDs, descriptions, versions, authors and categories, ignoring case. Combine a category with **Available**, **Installed**, **Updates**, **Official** or **Modules**. **Details** shows the URL, expected SHA-256 and version notes. Tap an image host to load just that screenshot; browsing the list does not fetch images.
3. **Check for updates** refreshes saved links, compares catalog versions against installed apps and reports updates and failed sources. With no links it compares the local index. A failed feed keeps its previous records. A refresh can add IDs, but cannot take over a local or another feed’s entries or roll its own records back to an older version. Missing entries are retained. **Import catalog → Remove link** stops refreshing a source without deleting its entries. Up to five links; no periodic fetch or automatic installation.
4. Choose **Review update** or **Review and install**. The installer verifies the downloaded archive’s SHA-256, package ID and version before review. An old catalog without a hash remains readable but needs a new index containing the hash before download. History entries are release notes, not alternate downloads.
5. **Community submission** accepts one pasted entry object (or a one-entry catalog), up to 32 KiB with a mandatory hash. This is a device-local queue of up to 20 distinct entries. Nothing is uploaded. Pending entries are persisted separately and cannot be installed. **Review submission → Accept** publishes the reviewed entry locally; **Reject** removes it. Acceptance does not confer official status or install anything. Catalog backups include published entries, not the queue or refresh links.

## Format 1

Example (replace the example URLs and the app digest with real values):

```json
{
  "format": 1,
  "apps": [
    {
      "id": "demo.note",
      "name": "Notes",
      "version": "1.10",
      "description": "Offline notebook",
      "author": "Alice",
      "category": "Tools",
      "url": "https://example.org/notes.integapp",
      "sha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
      "screenshots": ["https://example.org/notes.png"],
      "history": [{"version":"1.10","date":"2026-01-02","notes":"Added search"}]
    },
    {
      "type": "module",
      "id": "demo.theme",
      "name": "Ocean",
      "version": "1",
      "url": "https://example.org/ocean.json",
      "sha256": "f4cd8f039886ce711bff8cf545203dce5e7bcd77febca58b812293636f096744"
    }
  ]
}
```

* UTF-8 JSON, at most 512 KiB for the input and for the merged catalog, 1–200 entries. Use unique JSON keys, at most 16 levels of nesting and at most 512 entries per object or array. `type` defaults to `app`; use `module` for a module JSON download. Each `(type, id)` must be unique. The app and module namespaces are independent.
* Required strings: `id` (80, package ID syntax), `name` (48), `version` (40), `url` (2048). Optional: `description` (240), `author` (80), `category` (40). Lengths are UTF-16 code units. Avoid surrounding whitespace, control characters and direction overrides. `sha256` is 64 hex digits over the **exact download bytes** (`sha256sum file`), normalized to lowercase. It is required for modules, submissions, signed entries and installation.
* Optional `history`: up to 20 objects in display order, with `version` (40), optional `date` (24) and `notes` (480). Optional `screenshots`: up to six HTTPS URLs. PNG, JPEG or WebP, ≤2 MiB each, each side ≤4096 pixels and ≤8,388,608 pixels total; previews are sampled to a maximum side of 1024. All catalog, download and image URLs must use HTTPS without user info or fragments, including redirects (up to five).
* **Review module → Import module** checks the SHA-256, validates the module and matches its ID and name. The module download limit is 65,536 bytes. The example digest is for these exact UTF-8 bytes without a trailing newline: `{"format":1,"id":"demo.theme","name":"Ocean","host":{"homeTitle":"Ocean"}}`. Imported modules start disabled. Review the targets in **Settings → Modules** before enabling. The module format has no installed module version; the catalog version is descriptive only. Remove an existing module in Settings before replacing it.

## Official signatures

A hash detects a changed download but does not authenticate whoever chose that hash. The **Official · Signature verified** badge requires an entry-level RSA signature verified with the embedded IntegApp release public key (distribution certificate SHA-256 `5f63f3d2a5903f6ff10133b62fd06a764d584208459b2fc4453b88c4433bb670`). A self-reported `official` flag, author, key, host or local approval never confers this badge. Unsigned entries cannot replace an official record. A supplied but invalid signature rejects the catalog. The badge authenticates the entry, including the screenshot URLs, not the bytes served by a screenshot host. App package author signatures are separate.

For release maintainers only: review **every** entry and confirm the artifact hashes independently. On an offline machine with Python 3.10+, `cryptography`, the distribution PKCS#12 and `INTEGAPP_SIGNING_PASSWORD` set via a secret manager, run:

```sh
python3 tools/sign_catalog.py reviewed.json --keystore /secure/release.p12 --output signed.json
```

The tool checks the certificate pin, signs each entry and writes a new file. Publish only the resulting catalog and public artifacts. Community publishers should omit `signature`.

`signature` is standard Base64 of SHA256withRSA (PKCS#1 v1.5) over UTF-8 fields separated by a single NUL byte with no trailing separator: `IntegApp-Catalog/1`, `type`, `id`, `name`, `version`, `description`, `url`, lowercase `sha256`, `author`, `category`, decimal screenshot count, each screenshot URL, decimal history count, then each release’s `version`, `date`, `notes` in order. Missing optional strings are empty and missing arrays have count `0`. JSON layout and key ordering do not affect verification.
