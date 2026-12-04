# Signal Loom — Implementation Status

Updated: 2026-12-04

## Implemented on `personal-featherless`

This branch now contains a first UI refinement on top of the product/visual handoff:

- A local preference module stores the Loom palette choice in browser local storage.
- Settings exposes two options: **Monochrome** (default) and **Subtle category colors**.
- The current SearchMap uses muted grayscale by default and restrained category hues when enabled.
- The map's legend uses the same selected palette.
- The source cluster no longer rotates continuously while idle.
- Rotation accumulates only during active search and the graph retains its last orientation after the search stops.
- The scan sweep and hub pulse remain tied to the live search state.
- New result nodes retain their existing one-shot arrival reveal.
- No new runtime dependency was added.

## Existing Workhorse capabilities reused

The current application already has:
- A React/Vite research interface.
- Search orchestration and a configurable engine catalog.
- A Featherless model selector and inference integration.
- Search result clustering in the Map tab.
- Activity records with running/completed/failed states.
- Source records, citations, findings, and a conventional source list.
- Existing search ranking, deduplication, dork templates, and page extraction.

The map currently visualizes source clusters by search engine/category. It is not yet the complete Signal Loom graph.

## Event-ledger milestone implemented

The first typed event envelope now lives in `src/lib/researchEvents.ts` and is persisted inside the existing `activity_logs.details` JSON field under `loom_event` / `loom_schema_version`. This deliberately reuses the existing durable activity store rather than introducing a second database before the local-first storage migration is designed.

Currently emitted events:
- `search.started` — query, selected engines, and dork mode; attached to the running search activity row.
- `sources.persisted` — source database IDs, count, and original query; emitted only after the source insert returns persisted rows.
- `search.completed` — query and fused result count.
- `search.failed` — query and failure reason.

Legacy activity detail keys remain intact. The activity row's database ID and `created_at` remain the authoritative record identity and timestamp; the typed event timestamp is included for a stable event contract. This is an initial event spine, not yet a full event-sourced architecture or graph projection.

## Not implemented yet

The following remain product requirements, not completed features:
- Local-first personal runtime replacing mandatory Supabase auth/database.
- SQLite/FTS5 archive and durable local event store.
- Full typed domain event coverage for dork batches, extraction, model/tool activity, findings, annotations, and replay; current event envelope covers the main search lifecycle and persisted source batches only.
- Graph projection and UI rendering from the event ledger.
- Distinct task/provider/source/document/entity/claim/finding node types.
- Provenance-backed relationship edges, corroboration, and contradiction graph.
- Timeline and unified research archive views.
- Bounded Playwright browser fallback and broader adaptive crawl pipeline.
- Dedicated deep-web and historical-web connectors.
- Opt-in Tor/onion retrieval with isolation and safety limits.
- Structured multi-agent orchestration and evidence auditor.
- Large-graph clustering, minimap, filters, inspector, and accessible graph navigation.

## Validation status

The GitHub file updates succeeded. A local dependency install, TypeScript build, browser run, and automated test suite were not executed in this editing session. Do not treat this branch as build-verified until CI or a local build completes successfully.

## Next implementation priority

Before adding more graph visuals, create the durable research event model and connect existing search/activity/source operations to it. Then replace the current engine-cluster-only visualization incrementally with a graph that can show provenance-backed documents, entities, claims, and relationships.

## Latest refinement

The canvas now pauses its animation-frame loop once the graph is settled and no search is active. It wakes for a new result, a search start, a palette change, or a viewport resize. This avoids running an invisible animation loop in the background. During active search, rotation advances incrementally and the final orientation is retained when work stops.


## Latest engineering increment

The main search path now writes typed Signal Loom events into the existing activity log: search start, persisted source batch (including database source IDs), search completion, and search failure. This gives future graph projection a truthful event source while preserving the current schema and existing activity panel. No local build or browser validation was performed in this increment; verify with the repository build and smoke checks before merge.
