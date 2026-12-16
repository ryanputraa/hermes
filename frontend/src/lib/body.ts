import type { Body, Header } from './types'

/** The body's bytes, whichever way the API sent them. */
export function bodyBytes(body: Body): Uint8Array {
  if (body.encoding === 'utf8') return new TextEncoder().encode(body.content)
  const binary = atob(body.content)
  const out = new Uint8Array(binary.length)
  for (let i = 0; i < binary.length; i++) out[i] = binary.charCodeAt(i)
  return out
}

export function isJsonType(contentType: string | null): boolean {
  if (!contentType) return false
  const type = contentType.split(';')[0]!.trim().toLowerCase()
  return type === 'application/json' || type.endsWith('+json')
}

/** Pretty-printed JSON, or null when the text isn't JSON. */
export function prettyJson(text: string): string | null {
  const trimmed = text.trim()
  if (!trimmed || !'{["'.includes(trimmed[0]!) && !/^(-?\d|true|false|null)/.test(trimmed)) return null
  try {
    return JSON.stringify(JSON.parse(trimmed), null, 2)
  } catch {
    return null
  }
}

export type TokenKind = 'key' | 'string' | 'number' | 'literal' | 'punct' | 'space'
export interface Token {
  kind: TokenKind
  text: string
}

const TOKEN = /("(?:[^"\\]|\\.)*")(\s*:)?|(-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?)|(true|false|null)|([{}[\],:])|(\s+)/g

/**
 * Splits pretty JSON into tokens for colouring. Rendered as text nodes, never as HTML, so a hostile payload
 * stays text.
 */
export function tokenizeJson(pretty: string): Token[] {
  const tokens: Token[] = []
  let last = 0
  for (const m of pretty.matchAll(TOKEN)) {
    if (m.index > last) tokens.push({ kind: 'punct', text: pretty.slice(last, m.index) })
    if (m[1] !== undefined) {
      tokens.push({ kind: m[2] ? 'key' : 'string', text: m[1] })
      if (m[2]) tokens.push({ kind: 'punct', text: m[2] })
    } else if (m[3] !== undefined) tokens.push({ kind: 'number', text: m[3] })
    else if (m[4] !== undefined) tokens.push({ kind: 'literal', text: m[4] })
    else if (m[5] !== undefined) tokens.push({ kind: 'punct', text: m[5] })
    else tokens.push({ kind: 'space', text: m[6]! })
    last = m.index + m[0].length
  }
  if (last < pretty.length) tokens.push({ kind: 'punct', text: pretty.slice(last) })
  return tokens
}

export interface HexRow {
  offset: string
  hex: string
  ascii: string
}

/** A classic hex dump, 16 bytes a row, of at most {@code limit} bytes. */
export function hexDump(data: Uint8Array, limit = 64 * 1024): HexRow[] {
  const rows: HexRow[] = []
  const end = Math.min(data.length, limit)
  for (let start = 0; start < end; start += 16) {
    const slice = data.subarray(start, Math.min(start + 16, end))
    const hex = Array.from(slice, (b) => b.toString(16).padStart(2, '0'))
    const left = hex.slice(0, 8).join(' ')
    const right = hex.slice(8).join(' ')
    rows.push({
      offset: start.toString(16).padStart(8, '0'),
      hex: (right ? `${left}  ${right}` : left).padEnd(48, ' '),
      ascii: Array.from(slice, (b) => (b >= 0x20 && b < 0x7f ? String.fromCharCode(b) : '.')).join(''),
    })
  }
  return rows
}

/** Name-value pairs of a query string or form body, decoded, in order, repeats kept. */
export function formPairs(text: string | null): Header[] {
  if (!text) return []
  return Array.from(new URLSearchParams(text), ([name, value]) => ({ name, value }))
}

export function isFormType(contentType: string | null): boolean {
  return !!contentType && contentType.split(';')[0]!.trim().toLowerCase() === 'application/x-www-form-urlencoded'
}
