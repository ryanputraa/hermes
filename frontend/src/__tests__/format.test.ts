import { describe, expect, it } from 'vitest'
import { ago, bytes, forwardLabel, forwardTone, inboxUrl, pathWithQuery, signatureTone } from '../lib/format'

describe('format', () => {
  it('sizes', () => {
    expect(bytes(0)).toBe('0 B')
    expect(bytes(1023)).toBe('1023 B')
    expect(bytes(1536)).toBe('1.5 KB')
    expect(bytes(200 * 1024)).toBe('200 KB')
    expect(bytes(5 * 1024 * 1024)).toBe('5 MB')
  })

  it('relative times', () => {
    const now = Date.parse('2026-03-02T12:00:00Z')
    expect(ago('2026-03-02T11:59:58Z', now)).toBe('just now')
    expect(ago('2026-03-02T11:59:30Z', now)).toBe('30s ago')
    expect(ago('2026-03-02T11:57:00Z', now)).toBe('3m ago')
    expect(ago('2026-03-02T09:00:00Z', now)).toBe('3h ago')
    expect(ago('2026-02-27T12:00:00Z', now)).toBe('3d ago')
    // A clock running a little behind the server doesn't give "in the future".
    expect(ago('2026-03-02T12:00:10Z', now)).toBe('just now')
  })

  it('paths', () => {
    expect(pathWithQuery('', null)).toBe('/')
    expect(pathWithQuery('/a/b', 'x=1')).toBe('/a/b?x=1')
    expect(inboxUrl('abc', 'https://hermes.example')).toBe('https://hermes.example/h/abc')
  })

  it('signature tones', () => {
    expect(signatureTone('VALID')).toBe('good')
    expect(signatureTone('INVALID')).toBe('bad')
    expect(signatureTone('MISSING')).toBe('warn')
    expect(signatureTone('UNCHECKED')).toBe('neutral')
  })

  it('forward labels', () => {
    const base = { kind: 'FORWARD' as const, statusCode: null, error: null }
    expect(forwardLabel({ ...base, state: 'sending', tries: 0 })).toBe('Sending')
    expect(forwardLabel({ ...base, state: 'sending', tries: 2 })).toBe('Retrying (2)')
    expect(forwardLabel({ ...base, state: 'ok', tries: 1, statusCode: 200 })).toBe('200')
    expect(forwardLabel({ ...base, state: 'failed', tries: 3, statusCode: 503 })).toBe('503 ×3')
    expect(forwardLabel({ ...base, state: 'failed', tries: 3, error: 'connection refused' })).toBe('No answer ×3')
    expect(forwardLabel({ ...base, state: 'failed', tries: 0, error: 'not sent: the body was cut' })).toBe('Not sent')
    expect(forwardTone({ ...base, state: 'sending', tries: 0 })).toBe('busy')
    expect(forwardTone({ ...base, state: 'failed', tries: 1 })).toBe('bad')
  })
})
