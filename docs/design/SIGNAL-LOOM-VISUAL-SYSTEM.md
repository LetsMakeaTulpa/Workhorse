# Signal Loom — Visual System & Interaction Specification

## Design intent

Signal Loom should feel like a cartographic investigation instrument: precise, atmospheric, information-dense without being chaotic. The visual metaphor is woven evidence. Threads are relationships; nodes are sources, tasks, documents, entities, and findings. The metaphor must remain semantically honest.

## Visual language

- Base: deep charcoal / near-black navy, subtle grid, low-contrast panel borders.
- Primary signal: electric cyan and blue.
- Secondary categories: restrained amber, violet, teal, and green.
- Warning/conflict: warm red/orange, never used as decoration.
- Typography: highly legible sans-serif for UI; monospaced numerals/timestamps and technical metadata.
- Lines: thin, layered, directional only when direction has meaning.
- Glow: reserved for active selection, new events, and high-salience transitions. Avoid persistent bloom everywhere.
- Panels: translucent/dark solid surfaces with clear separation and readable contrast.
- Motion: short, purposeful transitions tied to event timestamps and state changes.

## Semantic colors and states

Color must never be the only carrier of meaning. Pair with labels/icons/shapes.

| State | Visual treatment | Meaning |
|---|---|---|
| Queued | muted outline + queue label | Task has not started |
| Active | animated pulse on the relevant node/thread | Work is genuinely in progress |
| Discovered | brief arrival highlight | New result received |
| Extracting | segmented progress on source/document edge | Extraction operation is running |
| Complete | stable solid node + completion label | Task completed successfully |
| Partial | split/dashed outline + partial label | Some content or work is missing |
| Blocked | crossed/locked marker + reason | Access/policy/network blocked |
| Failed | broken/dim thread + explicit failure label | Operation failed |
| Corroborated | solid relationship edge + evidence count | Independent evidence supports a claim |
| Contradicted | contrasting/dashed edge + conflict marker | Sources disagree |
| Selected | clear focus ring and inspector | User is inspecting this item |
| Pinned | pin/anchor marker | User saved this item for later |

## The Loom interaction model

### Node taxonomy
- Investigation: the question/root.
- Task: planned or running work unit.
- Provider: search engine, API, archive, or research layer.
- Source: canonical URL or source record.
- Document: fetched/extracted content artifact.
- Entity: person, place, organization, date, concept, identifier.
- Claim/finding: a statement linked to its evidence.
- Agent: named task role, not an autonomous unbounded persona.

Use shape and iconography in addition to color to distinguish types.

### Edge taxonomy
- dispatched-to
- returned-by
- extracted-from
- mentions
- same-entity
- corroborates
- contradicts
- derived-from
- temporal-before / temporal-after
- user-annotated

Every edge should have a provenance basis and be inspectable. Spatial proximity alone is not a relationship.

### Selection and inspection
Selecting a node:
1. Highlights the selected node and its first-degree relationships.
2. De-emphasizes unrelated graph regions without hiding them.
3. Opens a contextual inspector.
4. Shows the node's stable ID/type/status and source provenance.
5. Provides a direct path to source page, extracted text, supporting passages, and related findings.
6. Offers actions appropriate to the type: pin, annotate, open source, expand neighbors, hide from view, or report an incorrect relationship.

### Scale management
- Cluster large result sets by provider, domain, entity, date, or task.
- Provide a minimap and fit-to-view.
- Avoid rendering every raw search result as a permanent top-level node when thousands are returned; use clusters with counts and expand on demand.
- Preserve stable layout positions between updates when possible.
- Use progressive rendering and virtualization.
- Offer table and timeline alternatives for users who do not want a graph.

## Event-driven motion rules

The animation system must consume actual domain events. No fake node arrivals, random pulses, invented percentages, or decorative activity loops.

- A thread grows only after a real task dispatch.
- A source node appears only after a provider returns a result.
- A document node appears only after a fetch/extraction artifact exists.
- An extraction progress indicator reflects real reported progress, or uses indeterminate motion if the extractor cannot report a percentage.
- A relationship animates only after the relationship is recorded with provenance.
- A failed/blocked operation remains visible with its real status and reason.
- A completed agent/task settles; it does not keep pulsing.
- Replaying an investigation may animate recorded events in timestamp order, clearly labeled as replay.
- Live and replay modes must be visually distinguishable.
- Reduced-motion mode switches transitions to immediate state changes and preserves all labels/status indicators.

## Workspace layout

### Desktop
- Left rail: Workbench, Loom, Timeline, Archive.
- Left drawer: research layers, modes, agents, provider selection.
- Center: main work surface; Loom graph when selected.
- Right inspector: source/entity/task/finding details.
- Bottom dock: live activity, progress by phase, findings, source counts, warnings.
- Top bar: current question, run controls, model selector, settings.

### Mobile
- Default to a readable Workbench/Archive list view.
- Loom becomes a touch-friendly full-screen graph with bottom-sheet inspector.
- Avoid forcing three columns onto a narrow display.
- Provide large touch targets, accessible zoom controls, and a clear return-to-list action.

## Motion and accessibility
- Respect `prefers-reduced-motion` and provide an in-app toggle.
- Never encode status solely with animation or color.
- Keep text contrast high and labels readable at normal zoom.
- Provide keyboard navigation and focus states.
- Ensure graph nodes have accessible names and an equivalent structured list.
- Avoid flashing, rapid strobing, and continuous high-frequency movement.
- Pause nonessential motion when the tab is hidden or the user pauses the run.

## Visual reference assets
- `docs/design/assets/signal-loom-graph.svg`: vector concept of the live Loom and evidence relationships.
- `docs/design/assets/signal-loom-event-states.svg`: event-to-visual-state mapping.

These SVGs are repository-native concept references. They are not final UI screenshots or implementation code. Two generated dashboard concept images were also produced in the ChatGPT conversation; they should be manually added to this directory later if the user wants the exact raster images versioned in Git.

## Do / don't

Do:
- Make the research state immediately legible.
- Show provenance on interaction.
- Keep the graph responsive to actual events.
- Use restrained glow and strong hierarchy.
- Preserve a useful conventional source list.

Don't:
- Make the graph a decorative screensaver.
- Animate random particles to imply search activity.
- Show fabricated source counts, confidence scores, or progress.
- Treat all sources as equally trustworthy.
- Infer corroboration from duplicate copies of one source.
- Hide blocked or failed operations.
- Let the graph replace citations, notes, or exportable evidence.


## Palette behavior — refined decision

The default treatment is **monochrome**: quiet graphite/silver tones with minimal glow. An optional **category color** setting uses restrained, low-saturation hues to distinguish research layers (surface web, academic, community, deep web, dark web, OSINT). It is a functional aid, not decoration.

- Palette selection is user-controlled and stored locally on the device.
- Monochrome is the default, including first launch and storage-unavailable contexts.
- Category hues are muted and low-contrast enough not to compete with source titles or evidence text.
- Color is never the sole indicator of source type, task state, confidence, or failure.
- The settings control must preview the palette and describe what it changes.
- The selected palette must update the graph and legend together without restarting a research run.

### Motion refinement

The current Workhorse source map is the first implementation surface. Its cloud should settle when idle and retain its orientation between runs. Rotation, scan sweeps, and hub pulses are permitted only while a real search is active. New result arrival may use a brief one-shot reveal transition. Once the result is displayed, it becomes still.

The longer-term Loom graph should use the same rule: event-driven motion, not continuous ambient animation. A paused or completed investigation should be visually calm.
