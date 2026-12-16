import type { RequestSummary } from './types'

/**
 * Puts incoming summaries into a list kept newest first: new ids are added in place, known ids are replaced.
 * The live feed and page loads can overlap, so the same request may arrive more than once.
 */
export function mergeRequests(list: RequestSummary[], incoming: RequestSummary[]): RequestSummary[] {
  if (incoming.length === 0) return list
  const byId = new Map(list.map((r) => [r.id, r]))
  for (const r of incoming) byId.set(r.id, r)
  return Array.from(byId.values()).sort((a, b) => b.id - a.id)
}

/** Drops whatever is past the inbox's limit, as the server does when a new request arrives. */
export function keepNewest(list: RequestSummary[], max: number): RequestSummary[] {
  return list.length > max ? list.slice(0, max) : list
}
