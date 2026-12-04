/**
 * Signal Loom's first durable event contract.
 *
 * Events are stored inside the existing activity_logs.details JSON envelope. The activity row
 * remains the durable record (and supplies its database ID / created_at); this typed payload gives
 * the UI and future replay/projection code a stable domain vocabulary without a schema migration.
 */
export type ResearchEvent =
  | { type: 'search.started'; occurredAt: string; payload: { query: string; engines: string[]; useDorks: boolean } }
  | { type: 'search.completed'; occurredAt: string; payload: { query: string; resultCount: number } }
  | { type: 'search.failed'; occurredAt: string; payload: { query: string; reason: string } }
  | { type: 'sources.persisted'; occurredAt: string; payload: { query: string; sourceIds: string[]; count: number } };

export function createResearchEvent<T extends ResearchEvent['type']>(
  type: T,
  payload: Extract<ResearchEvent, { type: T }>['payload'],
): Extract<ResearchEvent, { type: T }> {
  return {
    type,
    occurredAt: new Date().toISOString(),
    payload,
  } as Extract<ResearchEvent, { type: T }>;
}

/** Namespaced envelope: legacy activity details remain intact and backwards-compatible. */
export function withResearchEvent<T extends Record<string, unknown>>(
  details: T,
  event: ResearchEvent,
): T & { loom_event: ResearchEvent; loom_schema_version: 1 } {
  return { ...details, loom_schema_version: 1, loom_event: event };
}
