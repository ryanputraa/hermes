import type { Delivery, Inbox, InboxRequest, RequestDetail, RequestSummary } from './types'

const TOKEN_KEY = 'hermes.token'

export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
    readonly fields: Record<string, string> = {},
  ) {
    super(message)
  }
}

// Kept for the browser tab only: closing it signs you out, and other sites' scripts can't read it.
export function getToken(): string | null {
  return sessionStorage.getItem(TOKEN_KEY)
}

export function setToken(token: string | null): void {
  if (token) sessionStorage.setItem(TOKEN_KEY, token)
  else sessionStorage.removeItem(TOKEN_KEY)
}

type Listener = () => void
const signedOut = new Set<Listener>()

/** Called when the server turns the saved token away, so the app can show the sign-in form again. */
export function onSignedOut(listener: Listener): () => void {
  signedOut.add(listener)
  return () => signedOut.delete(listener)
}

async function send(path: string, init: RequestInit = {}, token = getToken()): Promise<Response> {
  const headers = new Headers(init.headers)
  if (init.body) headers.set('Content-Type', 'application/json')
  if (token) headers.set('Authorization', `Bearer ${token}`)
  const response = await fetch(path, { ...init, headers })
  if (!response.ok) {
    let body: { error?: string; fields?: Record<string, string> } = {}
    try {
      body = await response.json()
    } catch {
      // Not JSON; fall back to the status text.
    }
    if (response.status === 401 && token === getToken()) {
      setToken(null)
      signedOut.forEach((l) => l())
    }
    throw new ApiError(response.status, body.error ?? (response.statusText || `HTTP ${response.status}`), body.fields ?? {})
  }
  return response
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const response = await send(path, init)
  if (response.status === 204) return undefined as T
  return (await response.json()) as T
}

const json = (body: unknown): RequestInit => ({ body: JSON.stringify(body) })

export const api = {
  /** Checks a token without saving it or signing anyone out. */
  checkToken: async (token: string) => {
    const response = await fetch('/api/auth', { headers: { Authorization: `Bearer ${token}` } })
    return response.ok
  },
  inboxes: () => request<Inbox[]>('/api/inboxes'),
  inbox: (id: number) => request<Inbox>(`/api/inboxes/${id}`),
  createInbox: (body: InboxRequest) => request<Inbox>('/api/inboxes', { method: 'POST', ...json(body) }),
  updateInbox: (id: number, body: InboxRequest) =>
    request<Inbox>(`/api/inboxes/${id}`, { method: 'PUT', ...json(body) }),
  deleteInbox: (id: number) => request<void>(`/api/inboxes/${id}`, { method: 'DELETE' }),
  clearInbox: (id: number) => request<{ deleted: number }>(`/api/inboxes/${id}/requests`, { method: 'DELETE' }),
  requests: (inboxId: number, before?: number, limit = 50) => {
    const query = new URLSearchParams({ limit: String(limit) })
    if (before !== undefined) query.set('before', String(before))
    return request<RequestSummary[]>(`/api/inboxes/${inboxId}/requests?${query}`)
  },
  request: (id: number) => request<RequestDetail>(`/api/requests/${id}`),
  deleteRequest: (id: number) => request<void>(`/api/requests/${id}`, { method: 'DELETE' }),
  replay: (id: number, url?: string) =>
    request<Delivery>(`/api/requests/${id}/replay`, { method: 'POST', ...json(url ? { url } : {}) }),
  /** The body exactly as it arrived. */
  raw: async (id: number) => (await send(`/api/requests/${id}/raw`)).blob(),
  /** The live stream can't send headers, so the token goes in the query; the server allows that here only. */
  streamUrl: (inboxId: number) => `/api/inboxes/${inboxId}/stream?token=${encodeURIComponent(getToken() ?? '')}`,
}
