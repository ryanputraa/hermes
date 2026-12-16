import type { ForwardStatus, SignatureScheme, SignatureStatus } from './types'

export function bytes(n: number): string {
  if (n < 1024) return `${n} B`
  if (n < 1024 * 1024) return `${trim(n / 1024)} KB`
  return `${trim(n / (1024 * 1024))} MB`
}

function trim(n: number): string {
  return n >= 100 ? Math.round(n).toString() : n.toFixed(1).replace(/\.0$/, '')
}

/** "just now", "5s ago", "3m ago", "2h ago", "4d ago", then the date. */
export function ago(iso: string, now: number = Date.now()): string {
  const seconds = Math.max(0, Math.round((now - new Date(iso).getTime()) / 1000))
  if (seconds < 5) return 'just now'
  if (seconds < 60) return `${seconds}s ago`
  const minutes = Math.floor(seconds / 60)
  if (minutes < 60) return `${minutes}m ago`
  const hours = Math.floor(minutes / 60)
  if (hours < 24) return `${hours}h ago`
  const days = Math.floor(hours / 24)
  if (days < 30) return `${days}d ago`
  return new Date(iso).toLocaleDateString()
}

export function dateTime(iso: string): string {
  return new Date(iso).toLocaleString(undefined, {
    year: 'numeric',
    month: 'short',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
  })
}

export function pathWithQuery(path: string, query: string | null): string {
  const p = path || '/'
  return query ? `${p}?${query}` : p
}

export const schemeLabels: Record<SignatureScheme, string> = {
  NONE: 'No check',
  GITHUB: 'GitHub',
  STRIPE: 'Stripe',
  STANDARD: 'Standard Webhooks',
  HMAC: 'HMAC-SHA256',
}

export const signatureLabels: Record<SignatureStatus, string> = {
  UNCHECKED: 'Not checked',
  VALID: 'Valid',
  INVALID: 'Invalid',
  MISSING: 'Missing',
}

export type Tone = 'good' | 'bad' | 'warn' | 'neutral' | 'busy'

export function signatureTone(status: SignatureStatus): Tone {
  return status === 'VALID' ? 'good' : status === 'INVALID' ? 'bad' : status === 'MISSING' ? 'warn' : 'neutral'
}

/** A short label for the request list, such as "200", "503 ×3", "No answer" or "Sending". */
export function forwardLabel(f: ForwardStatus): string {
  if (f.state === 'sending') return f.tries > 0 ? `Retrying (${f.tries})` : 'Sending'
  const what = f.statusCode !== null ? String(f.statusCode) : f.error?.startsWith('not sent') ? 'Not sent' : 'No answer'
  return f.tries > 1 ? `${what} ×${f.tries}` : what
}

export function forwardTone(f: ForwardStatus): Tone {
  return f.state === 'sending' ? 'busy' : f.state === 'ok' ? 'good' : 'bad'
}

/** The public URL of an inbox on this server. */
export function inboxUrl(slug: string, origin: string = window.location.origin): string {
  return `${origin}/h/${slug}`
}
