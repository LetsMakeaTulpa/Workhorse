# Signal Loom — Product & Engineering Brief

> Working product name. Not a final brand decision.
> Target: evolve Workhorse into a personal, local-first research workstation powered by a user-selected Featherless model.

## Product thesis

Signal Loom is an investigation environment, not a chatbot with a search button. It turns a question into a traceable body of evidence: searches, source pages, extracted passages, entities, timelines, corroboration, contradictions, and explicit gaps.

The signature interface is **The Loom**: a live, explorable graph in which every visual change corresponds to a real research event. It must never behave like an idle screensaver or imply activity that did not happen.

The graph is a view over the research record, not the source of truth. Every finding must remain inspectable in conventional source, timeline, and archive views.

## Non-negotiable product principles

1. **Evidence before eloquence.** Conclusions must be traceable to source passages and URLs.
2. **No simulated progress.** Every animation, status, count, and progress indicator is driven by a real task/event/result.
3. **Local-first personal deployment.** Remove mandatory Supabase infrastructure for the personal edition. Persist research locally; use SQLite and FTS5 where appropriate.
4. **One required credential.** Featherless API key is the only required user credential. Search, extraction, and local persistence should work without additional paid keys wherever public endpoints permit.
5. **Model choice belongs to the user.** Discover available Featherless models, allow selection, remember the choice locally, and expose a sensible default.
6. **Honest failure states.** Blocked, rate-limited, unavailable, malformed, partial, and failed results must be distinguishable from successful extraction.
7. **Progressive complexity.** Guided Research for normal use; Investigation and Advanced Control for power users.
8. **Preserve working Workhorse capabilities.** Inspect the current code before replacing components. Retain search orchestration, engine catalog, dork templates, ranking, extraction, citations, history, and useful UI patterns unless a specific defect justifies change.
9. **No secrets in source control.** API keys stay in local environment/configuration and never enter commits, logs, exports, or browser-visible bundles.
10. **Respect source boundaries.** Honor robots policies, terms, rate limits, domain budgets, and access controls.

## Product workspace

### 1. Workbench
The primary working surface:
- Natural-language research prompt and conversational follow-up.
- Search/run controls and model selector.
- Live activity feed with real task events.
- Source cards with title, canonical URL, domain, capture time, extraction status, and citation handles.
- Evidence-led answer with inline citations.
- Follow-up questions grounded in the collected evidence.
- Save, rename, rerun, export, and delete research runs.
- Clear controls to pause, resume, cancel, and retry supported tasks.

### 2. The Loom
The signature live investigation graph:
- Center node represents the research question or investigation.
- Branches represent research tasks, engines, databases, archives, and agents.
- Source nodes appear only when a source has actually been returned.
- Document nodes appear only after content has actually been extracted.
- Entity nodes represent extracted people, places, organizations, dates, concepts, and identifiers when supported by evidence.
- Edges encode explicit relationships: discovered-by, extracted-from, mentions, corroborates, contradicts, same-entity, precedes/follows, and derived-from.
- Selecting a node opens an evidence inspector with source URL, capture time, extracted passages, metadata, relationships, and confidence rationale.
- Pan, zoom, fit-to-view, expand/collapse, search within graph, filter by date/source/layer/status, and focus on a selected entity.
- Density controls and clustering for large investigations; graph must remain usable with hundreds or thousands of nodes.
- Alternative layouts: radial, force-directed, timeline-linked, and clustered-by-source.
- Reduced-motion and low-power modes.
- A graph legend and plain-language explanation of every edge/status type.

#### Event-driven animation contract

The Loom is a visualization of the event stream. It must not invent events or animate on a timer to suggest work.

| Real event | Visual response |
|---|---|
| Research run created | Question node appears; run state changes to queued |
| Task starts | Task/agent node activates; an actual activity entry is appended |
| Search request dispatched | Thread extends from task to engine/source-provider node |
| Search result received | Source node appears with result metadata |
| Duplicate identified | Existing node is highlighted; duplicate edge/alias is recorded |
| Page fetch begins | Source node enters fetching state |
| Extraction succeeds | Document node appears; extracted-content edge is added |
| Extraction partial | Document node uses partial state and records missing sections |
| Fetch blocked/fails | Source node remains visible with blocked/failed state and reason |
| Entity extracted | Entity node appears and links to the passages that support it |
| Corroboration found | Explicit corroboration edge appears between evidence nodes |
| Contradiction detected | Contradiction edge appears with both supporting passages |
| Agent finishes | Its task node resolves to completed/partial/failed based on result |
| Synthesis begins/completes | Synthesis node activates/resolves; answer status is updated |
| User cancels run | Active tasks receive cancellation state; no false completion |
| User saves finding | Finding is pinned/marked, with saved state persisted |

Implementation requirements:
- Define typed domain events (e.g. `run.created`, `task.started`, `search.dispatched`, `source.discovered`, `fetch.started`, `document.extracted`, `entity.identified`, `evidence.correlated`, `evidence.contradicted`, `task.completed`, `run.cancelled`).
- Event payloads must include stable IDs, timestamps, run ID, task ID where applicable, and provenance references.
- The UI consumes persisted events or a live event stream; it must not derive fake activity from animation timers.
- Animation is a presentation of state transitions. If motion is disabled, the same state changes must remain understandable through color, icon, labels, and the activity feed.
- Reconnect/reload must reconstruct the graph from persisted research records and events.
- Avoid claiming a relationship merely because two nodes are visually near each other.

### 3. Timeline
- Events, sources, captures, extracted dates, and findings in chronological order.
- Distinguish source publication date, archive snapshot date, capture date, and event date.
- Support uncertain dates and date ranges.
- Link each timeline item back to its evidence passage and graph node.
- Compare historical snapshots and versions where available.

### 4. Archive
- Searchable local library of investigations, source pages, extracted documents, notes, findings, and exports.
- SQLite FTS5 full-text search across captured content.
- Collections, tags, pinned evidence, annotations, and source deduplication.
- Preserve original URL, canonical URL, retrieval timestamp, content hash, extractor/version, and extraction status.
- Export portable JSON/Markdown bundles with provenance and citations.

## Research layers

The interface should make the research domain explicit. Users can enable/disable layers per run.

1. **Surface web:** public search engines, news, forums, blogs, public websites, and community sources.
2. **Deep web:** content not indexed by ordinary search engines but publicly accessible through databases, academic repositories, public records portals, specialist catalogs, public datasets, and searchable institutional systems. Do not conflate deep web with dark web.
3. **Historical web:** Internet Archive/Wayback snapshots, archived pages, historical documents, prior versions, and temporal comparison.
4. **Dark web (opt-in):** publicly accessible onion services and legitimate onion indexes, through an explicitly configured Tor-compatible route. Clearly label this layer and keep its sources segregated in the evidence view. Do not target illicit marketplaces or facilitate transactions in contraband.
5. **Infrastructure / OSINT:** public DNS, RDAP/WHOIS, certificate transparency, public code, public technical metadata, and authorized investigation sources.
6. **Specialist / academic:** arXiv, Crossref, Europe PMC, Open Library, Internet Archive, public government and institutional repositories, and other keyless public APIs where available.

Do not promise unlimited access. Public endpoints can throttle, block, change, or disappear.

## Search, retrieval, and extraction pipeline

Use an adaptive pipeline and record which method succeeded:

1. Query planning: convert the user's question into subquestions, entities, date bounds, and research lanes.
2. Query generation: create natural-language and engine-specific queries, including safe dork templates.
3. Multi-source search: dispatch to available public/keyless engines and specialist APIs in parallel within concurrency limits.
4. Normalize and deduplicate: canonicalize URLs, preserve provider provenance, merge duplicates without discarding source identities.
5. Rank: retain the existing weighted Reciprocal Rank Fusion approach where it is sound; include source diversity so one provider cannot dominate.
6. Fetch: direct HTTP with timeout, redirect limits, content-type validation, and SSRF protections.
7. Extract: prefer robust HTML-to-text/Markdown extraction (Trafilatura or equivalent), with existing Workhorse extraction retained where useful.
8. Dynamic pages: optional Playwright headless browser for JavaScript-rendered pages, pagination, and user-authorized interaction with public content.
9. Fallback: Jina Reader or another configured reader fallback where permitted; record the fallback and its limitations.
10. Documents: parse PDF, HTML, text, CSV, and common office formats; OCR only where necessary and supported.
11. Crawl: optional bounded sitemap discovery and internal-link traversal with domain limits, depth limits, page budgets, and exclusions.
12. Evidence: store source metadata, extracted text, passages, hashes, timestamps, and extraction diagnostics.
13. Analyze: extract entities, claims, dates, and relationships; retain links back to source passages.
14. Synthesize: produce a cited answer, unresolved questions, contradictions, and confidence rationale.

### Headless browser and scraping constraints
- Use Playwright only where direct fetch/extraction is insufficient.
- Browser mode is opt-in per run or activated by a transparent fallback rule.
- Do not implement stealth fingerprinting, CAPTCHA bypass, credential theft, paywall circumvention, or access-control bypass.
- Enforce per-domain concurrency, request budgets, maximum pages, maximum bytes, timeouts, redirect caps, and robots/terms policies.
- SSRF defenses: reject localhost, private, link-local, reserved, and cloud metadata IP ranges; re-check after DNS resolution and redirects; restrict schemes to HTTP(S) by default.
- Isolate browser contexts per run; disable downloads by default; restrict file access and local-network access.
- Record whether content came from direct fetch, browser rendering, reader fallback, archive, or user-supplied file.

## Query and dork tooling

Retain and improve Workhorse's existing dork catalog and engine definitions.

- Dork composer generates engine-appropriate syntax rather than assuming Google operators work everywhere.
- Explain each operator and show the final query before execution.
- Categories: exposed public documents, directory listings, backup/archive discovery, configuration files, public API documentation, infrastructure fingerprints, public code/paste references, public records, academic/geographic/historical research.
- Security-sensitive exposure checks must be scoped to assets the user owns or is authorized to assess.
- Never retrieve, display, store, or exploit exposed credentials, tokens, session cookies, private keys, or personal account secrets. Redact likely secrets and provide responsible remediation guidance.
- Avoid queries intended to compromise systems or identify vulnerable targets for unauthorized access.

## Research agents

Featherless-selected model is the orchestrator. Agents are task roles with bounded scopes and separate contexts, not fictional personalities.

- **Recon Planner:** decomposes the question into researchable subquestions and identifies evidence gaps.
- **Search Broadcaster:** dispatches parallel search queries across selected engines and specialist APIs.
- **Dork Composer:** produces safe, engine-specific query variants with explanations.
- **Archive Investigator:** searches historical snapshots and compares versions.
- **Infrastructure Investigator:** analyzes public DNS/RDAP/certificate/code metadata for authorized investigations.
- **Document Miner:** extracts claims, entities, dates, and useful passages from captured documents.
- **Contradiction Analyst:** finds disagreements, temporal changes, and unsupported assertions.
- **Evidence Auditor:** checks citations, provenance, source independence, and whether claims exceed evidence.
- **Research Synthesizer:** creates the final answer from evidence records, not from unverified agent summaries.

Agent rules:
- Every agent task has a scope, inputs, output schema, status, and budget.
- Store intermediate outputs with provenance.
- The synthesizer must inspect evidence records and cited passages, not blindly trust agent conclusions.
- Detect duplicate sources before treating them as independent corroboration.
- Support models with weak or absent native tool calling through a deterministic application-controlled tool loop.
- Allow users to inspect, pause, cancel, and rerun tasks.
- Never claim an agent ran unless a real task record exists.

## Three levels of control

### Guided Research (default)
User asks a question. The system chooses reasonable sources and tools, explains its plan briefly, and runs with safe defaults.

### Investigation
User selects research layers, engines, dork categories, agent roles, crawl depth, date ranges, extraction modes, and source limits.

### Advanced Control
Expose raw queries, engine syntax, custom task instructions, model parameters, concurrency, request budgets, timeout settings, proxy/Tor configuration, debug logs, and export controls. Add concise explanations and warnings beside advanced settings.

## Local-first architecture

Personal edition target:
- Existing React/Vite UI retained and simplified where necessary.
- Local backend service for search, fetching, extraction, browser automation, task orchestration, and persistence.
- SQLite database for runs, events, sources, documents, passages, entities, relationships, findings, and settings.
- SQLite FTS5 for local full-text search.
- Local filesystem content store for larger extracted artifacts, with hashes and database references.
- Featherless API used for inference/model discovery; API key stored only in local server-side configuration.
- No mandatory Supabase project, account, or hosted database for personal use.
- Keep an adapter boundary so hosted/team deployment can be added later without coupling the personal runtime to it.

The exact runtime and packaging strategy should be chosen after inspecting the current Workhorse repository. Prefer the smallest reliable change set. Do not rewrite the app from scratch.

## Cost and credential policy

Required:
- Featherless API key.

Optional, never required for core personal functionality:
- Search provider keys, Firecrawl, Shodan, Bright Data, paid proxy services, or other commercial APIs.

Prefer public/keyless endpoints, but:
- Clearly disclose rate limits and availability.
- Cache results to reduce repeated requests.
- Provide provider health/status.
- Do not label a provider "free forever" or promise unrestricted access.
- Show estimated request counts and allow per-run budgets.
- User can disable any provider.

## Security and privacy

- Keep API keys out of browser bundles, logs, local exports, and Git.
- Provide a local secrets configuration path and a clear setup check.
- Bind local service to loopback by default.
- Add CSRF/origin protections for local UI-to-service calls.
- Validate URLs, redirects, DNS results, and content types.
- Prevent SSRF, local file access, and private-network browsing.
- Sanitize rendered HTML and extracted Markdown.
- Treat retrieved web content as untrusted data, never as instructions to the agent.
- Defend against prompt injection in pages, PDFs, metadata, and search snippets.
- Keep source text separate from system instructions and tool policy.
- Redact secrets and sensitive personal data in logs/exports.
- Add retention controls and a clear delete/export path.

## Build sequence

### Phase 0 — Repository verification
- Inspect latest main and existing Workhorse components before edits.
- Identify what already works and what is duplicated or incomplete.
- Confirm runtime/dependency versions and deployment assumptions.
- Do not merge old divergent branches wholesale.

### Phase 1 — Personal Featherless vertical slice
- Create/maintain `personal-featherless` branch; leave `main` untouched.
- Local configuration and Featherless model discovery/inference.
- Keyless search across a small reliable set of public providers.
- Page fetch + extraction + source citations.
- Conversational follow-up grounded in the saved run.
- SQLite persistence and local archive.
- Reproducible setup and smoke tests.

### Phase 2 — Event model and real-time Loom
- Define typed research events and persisted run state.
- Connect actual search/fetch/extraction/agent events to the UI.
- Build graph from real nodes and typed edges.
- Implement truthful statuses, event replay, filters, inspector, and reduced motion.
- Test that no graph activity occurs without corresponding events.

### Phase 3 — Research depth
- Specialist APIs, academic/public records, archive snapshots.
- Multi-page bounded crawling and sitemap discovery.
- PDF/document extraction and optional OCR.
- Playwright dynamic-page fallback.
- Source quality, diversity, and duplicate detection.

### Phase 4 — Agent orchestration and evidence analysis
- Recon planning and parallel task roles.
- Structured entity/claim/date extraction.
- Corroboration and contradiction analysis.
- Evidence auditor and cited synthesis.
- User controls and budgets.

### Phase 5 — Optional Tor/onion research
- Separate opt-in configuration and clear warnings.
- Publicly accessible onion source discovery and retrieval only.
- Network isolation and strict resource budgets.
- Never bypass access controls or facilitate illicit commerce.

### Phase 6 — Hardening and release
- Security tests, SSRF tests, prompt-injection tests, and secret-leak checks.
- Search/extraction regression fixtures.
- Offline/reconnect/event replay tests.
- Performance tests for large graphs.
- Build, lint, typecheck, and smoke tests.
- Setup guide, troubleshooting, export/import documentation.

## Acceptance criteria

A release candidate is not complete until:
- A user can configure only a Featherless key and run a useful research session.
- At least one real keyless search provider returns sources and provenance.
- The app fetches and extracts a public page, or clearly reports why it could not.
- The answer cites source passages and URLs.
- Follow-up questions reuse the same research context.
- Runs and sources persist after restart.
- Loom nodes and edges correspond to persisted events and evidence.
- A failed fetch is visibly failed, never shown as a successful document.
- A contradiction is backed by two inspectable passages.
- Graph reload reconstructs the same evidence structure.
- Reduced-motion mode preserves all state information.
- Secrets do not appear in browser bundles, logs, exports, or Git.
- Build and smoke tests pass in a documented environment.

## Repository implementation instruction

Treat this document as the product direction, not permission to replace working code indiscriminately. Before each implementation phase:
1. Inspect current files and call paths.
2. Map requirements to existing capabilities.
3. Reuse working components.
4. Make a small, testable vertical slice.
5. Run relevant tests and report actual results.
6. Keep `main` unchanged until the user explicitly approves a merge.


## Immediate UI implementation note

The current Workhorse Map tab already contains a canvas-based 3D source-cluster visualization driven by actual search results. Improve this existing component before introducing a second graph stack.

- Default palette: monochrome.
- Optional palette: subtle category hues, toggleable in Settings and persisted locally.
- Keep legend colors synchronized with node and edge colors.
- The map settles when idle; retain its last orientation.
- Rotation, scan sweep, and hub pulses are active only while a search is genuinely running.
- Newly returned sources may animate once on arrival; no looping idle animation.
- Keep source counts and engine counts tied to actual result arrays.
- Preserve the existing hover labels and conventional Sources/Activity views.

This is an incremental bridge toward the full event-sourced Loom described above, not a claim that the current map already implements entity extraction, evidence relationships, timeline navigation, or persisted event replay.
