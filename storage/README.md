# storage/ — portable deep storage

A committed area for deep-storing things as plain files: search runs, sources, conversations,
saved searches, presets, collections, exports, and archived items. Everything here is UTF-8 text
(JSON or Markdown), so it can be moved around freely.

## Moving it in or out

- Download one file: open it on GitHub and use **Raw**, or fetch
  `https://raw.githubusercontent.com/LetsMakeaTulpa/Workhorse/main/storage/<type>/<id>.json`
- Download the whole tree: **Code → Download ZIP** on the repo page, or
  `git clone <repo-url>` and copy `storage/` out.
- Upload into a new project or location: copy `storage/` into that project as-is. Nothing here
  depends on the rest of the repo, on `node_modules`, or on git history.

## Layout

| directory | stores |
|---|---|
| `conversations/` | exported chat conversations |
| `runs/` | immutable search runs (query, engines, dorks, plan, fused results, timestamps) |
| `sources/` | normalized evidence items with stable IDs and provenance |
| `saved-searches/` | repeatable query definitions you can rerun |
| `presets/` | model + engine + dork combinations (IDs and config, never secrets) |
| `collections/` | groups of searches and sources |
| `exports/` | regenerable export bundles for offline reading |
| `archive/` | retired items; keep them, do not delete history |

## Format rules

- One item per file: `storage/<type>/<id>.json`, where `<id>` is an ISO date plus a slug,
  e.g. `2026-12-01-sec-filings.json`.
- Item shape:

```json
{
  "id": "2026-12-01-sec-filings",
  "type": "run",
  "created": "2026-12-01T00:00:00Z",
  "title": "SEC filings for Tesla",
  "tags": ["sec", "filings"],
  "payload": {}
}
```

- Register every item in [manifest.json](manifest.json) with
  `{ "id", "type", "file", "created", "title", "tags" }`.
- Text only: no binaries, no git-lfs, no large zips (the root `.gitignore` already excludes
  `fieldwork-project.zip`; regenerate exports instead of committing them).
- **No secrets.** No provider keys, no `.env` values, no key dumps — see
  [CONTRIBUTING.md](../CONTRIBUTING.md) § Secrets. `keys.txt`, `keys*.txt`, `.env.functions` and
  `.env*` are already gitignored; do not paste their contents here either.
