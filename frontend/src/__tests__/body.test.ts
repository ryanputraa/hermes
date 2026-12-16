import { describe, expect, it } from 'vitest'
import { bodyBytes, formPairs, hexDump, isFormType, isJsonType, prettyJson, tokenizeJson } from '../lib/body'

describe('body', () => {
  it('decodes either encoding to bytes', () => {
    expect(Array.from(bodyBytes({ encoding: 'utf8', content: 'é' }))).toEqual([0xc3, 0xa9])
    expect(Array.from(bodyBytes({ encoding: 'base64', content: 'AP8=' }))).toEqual([0, 255])
  })

  it('recognises JSON and form types', () => {
    expect(isJsonType('application/json; charset=utf-8')).toBe(true)
    expect(isJsonType('application/vnd.github+json')).toBe(true)
    expect(isJsonType('text/plain')).toBe(false)
    expect(isJsonType(null)).toBe(false)
    expect(isFormType('application/x-www-form-urlencoded; charset=UTF-8')).toBe(true)
    expect(isFormType('multipart/form-data')).toBe(false)
  })

  it('pretty-prints JSON and leaves other text alone', () => {
    expect(prettyJson(' {"a":[1,true]} ')).toBe('{\n  "a": [\n    1,\n    true\n  ]\n}')
    expect(prettyJson('42')).toBe('42')
    expect(prettyJson('hello')).toBeNull()
    expect(prettyJson('{"a":')).toBeNull()
    expect(prettyJson('')).toBeNull()
  })

  it('tokenizes without losing a character', () => {
    const pretty = prettyJson('{"key":"va\\"lue","n":-1.5e3,"ok":null,"list":["<script>"]}')!
    const tokens = tokenizeJson(pretty)
    expect(tokens.map((t) => t.text).join('')).toBe(pretty)
    expect(tokens.find((t) => t.kind === 'key')?.text).toBe('"key"')
    expect(tokens.filter((t) => t.kind === 'string').map((t) => t.text)).toEqual(['"va\\"lue"', '"<script>"'])
    expect(tokens.find((t) => t.kind === 'number')?.text).toBe('-1500')
    expect(tokens.find((t) => t.kind === 'literal')?.text).toBe('null')
  })

  it('dumps hex in rows of 16 with printable ASCII', () => {
    const data = new Uint8Array(20).map((_, i) => (i === 0 ? 0x41 : i))
    const rows = hexDump(data)
    expect(rows).toHaveLength(2)
    expect(rows[0]!.offset).toBe('00000000')
    expect(rows[0]!.hex).toBe('41 01 02 03 04 05 06 07  08 09 0a 0b 0c 0d 0e 0f')
    expect(rows[0]!.ascii).toBe('A...............')
    expect(rows[1]!.offset).toBe('00000010')
    expect(rows[1]!.hex.trimEnd()).toBe('10 11 12 13')
    expect(rows[1]!.hex).toHaveLength(48)
  })

  it('stops the dump at the limit', () => {
    expect(hexDump(new Uint8Array(1000), 64)).toHaveLength(4)
  })

  it('splits query strings and forms, keeping repeats', () => {
    expect(formPairs('a=1&b=two+words&a=%C3%A9')).toEqual([
      { name: 'a', value: '1' },
      { name: 'b', value: 'two words' },
      { name: 'a', value: 'é' },
    ])
    expect(formPairs(null)).toEqual([])
  })
})
