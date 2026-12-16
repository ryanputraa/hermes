import type { RequestDetail } from './types'
import { bodyBytes } from './body'

// Set by curl itself, or only meaningful on the connection the request first came in on.
const SKIPPED = new Set([
  'host',
  'content-length',
  'connection',
  'keep-alive',
  'transfer-encoding',
  'te',
  'trailer',
  'upgrade',
  'expect',
  'accept-encoding',
  'proxy-connection',
])

/** Quotes a word for a POSIX shell. */
export function shellQuote(s: string): string {
  return /^[A-Za-z0-9_@%+=:,./-]+$/.test(s) ? s : `'${s.replace(/'/g, `'\\''`)}'`
}

/**
 * A curl command that sends the request again, to the given URL or to where it first arrived. A text body goes
 * inline; a binary one is decoded from base64 on the fly, so the command still pastes into one terminal line.
 */
export function toCurl(r: RequestDetail, url: string): string {
  const parts = ['curl']
  if (r.method !== 'GET' || r.body.content) parts.push('-X', shellQuote(r.method))
  parts.push(shellQuote(url))
  for (const h of r.headers) {
    if (SKIPPED.has(h.name.toLowerCase())) continue
    parts.push('-H', shellQuote(`${h.name}: ${h.value}`))
  }
  if (!r.body.content) return parts.join(' ')
  if (r.body.encoding === 'utf8') {
    parts.push('--data-binary', shellQuote(r.body.content))
    return parts.join(' ')
  }
  // Check the bytes decode before promising a command.
  bodyBytes(r.body)
  parts.push('--data-binary', '@-')
  return `printf %s ${shellQuote(r.body.content)} | base64 -d | ${parts.join(' ')}`
}
