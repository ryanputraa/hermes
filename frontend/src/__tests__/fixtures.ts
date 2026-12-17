import type { Inbox, RequestDetail, RequestSummary } from '../lib/types'

export function respond(status: number, body?: unknown, headers: Record<string, string> = {}) {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', ...headers },
  })
}

export const inbox: Inbox = {
  id: 3,
  slug: 'github-app',
  name: 'GitHub app',
  createdAt: '2026-03-02T08:00:00Z',
  responseStatus: 200,
  responseContentType: 'application/json',
  responseBody: '{"ok":true}',
  forwardUrl: 'http://localhost:3000/webhooks',
  forwardEnabled: true,
  maxRequests: 500,
  signatureScheme: 'GITHUB',
  signatureSecretSet: true,
  signatureHeader: null,
  requestCount: 2,
}

export function summary(id: number, extra: Partial<RequestSummary> = {}): RequestSummary {
  return {
    id,
    inboxId: inbox.id,
    method: 'POST',
    path: '/push',
    query: null,
    contentType: 'application/json',
    bodySize: 42,
    truncated: false,
    remoteAddr: '203.0.113.9',
    receivedAt: '2026-03-02T08:00:00Z',
    signatureStatus: 'VALID',
    forward: null,
    ...extra,
  }
}

export function detail(id: number, extra: Partial<RequestDetail> = {}): RequestDetail {
  return {
    id,
    inboxId: inbox.id,
    inboxSlug: inbox.slug,
    method: 'POST',
    path: '/push',
    query: 'ref=main&ref=dev',
    headers: [
      { name: 'Content-Type', value: 'application/json' },
      { name: 'X-GitHub-Event', value: 'push' },
      { name: 'Host', value: 'hermes.example' },
    ],
    contentType: 'application/json',
    body: { encoding: 'utf8', content: '{"ref":"refs/heads/main","size":3}' },
    bodySize: 34,
    truncated: false,
    remoteAddr: '203.0.113.9',
    receivedAt: '2026-03-02T08:00:00Z',
    signatureStatus: 'VALID',
    signatureDetail: 'signature matches',
    deliveries: [],
    ...extra,
  }
}
