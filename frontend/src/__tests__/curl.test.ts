import { describe, expect, it } from 'vitest'
import { execFileSync } from 'node:child_process'
import { shellQuote, toCurl } from '../lib/curl'
import { detail } from './fixtures'

describe('copy as curl', () => {
  it('quotes only what needs quoting', () => {
    expect(shellQuote('https://x.example/a?b=1')).toBe("'https://x.example/a?b=1'")
    expect(shellQuote('plain-word')).toBe('plain-word')
    expect(shellQuote("it's")).toBe(`'it'\\''s'`)
  })

  it('builds a command with headers and a text body', () => {
    const cmd = toCurl(detail(1), 'https://hermes.example/h/github-app/push?ref=main')
    expect(cmd).toBe(
      "curl -X POST 'https://hermes.example/h/github-app/push?ref=main' -H 'Content-Type: application/json' " +
        "-H 'X-GitHub-Event: push' --data-binary '{\"ref\":\"refs/heads/main\",\"size\":3}'",
    )
    // Host is curl's job.
    expect(cmd).not.toContain('Host:')
  })

  it('leaves out -X for a plain GET', () => {
    const cmd = toCurl(detail(1, { method: 'GET', headers: [], body: { encoding: 'utf8', content: '' } }), 'http://h/x')
    expect(cmd).toBe('curl http://h/x')
  })

  it('pipes binary bodies through base64', () => {
    const cmd = toCurl(detail(1, { body: { encoding: 'base64', content: 'AP8=' }, headers: [] }), 'http://h/x')
    expect(cmd).toBe('printf %s AP8= | base64 -d | curl -X POST http://h/x --data-binary @-')
    // And the bytes really come out the other end.
    const out = execFileSync('sh', ['-c', `curl() { od -An -tx1; }; ${cmd}`]).toString()
    expect(out.trim()).toBe('00 ff')
  })

  it('survives hostile values when run by a real shell', () => {
    const nasty = `'; echo pwned; '$(id)\`x\``
    const cmd = toCurl(
      detail(1, { headers: [{ name: 'X-Evil', value: nasty }], body: { encoding: 'utf8', content: nasty } }),
      'http://h/x',
    )
    // Replace curl with a function that prints its arguments, one per line.
    const out = execFileSync('sh', ['-c', `curl() { for a in "$@"; do printf '%s\\n' "$a"; done; }; ${cmd}`]).toString()
    expect(out.split('\n')).toEqual(['-X', 'POST', 'http://h/x', '-H', `X-Evil: ${nasty}`, '--data-binary', nasty, ''])
  })
})
