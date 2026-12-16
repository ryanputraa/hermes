import { describe, expect, it } from 'vitest'
import { emptyForm, formFrom, toRequest, validate } from '../lib/inboxForm'
import { inbox } from './fixtures'

describe('inbox form', () => {
  it('sends the slug only when creating', () => {
    const form = { ...emptyForm(), name: ' Hooks ', slug: 'my-hooks' }
    expect(toRequest(form, false)).toMatchObject({ name: 'Hooks', slug: 'my-hooks', signatureSecret: '' })
    expect(toRequest(form, true).slug).toBeUndefined()
  })

  it('keeps a saved secret unless told to clear it', () => {
    const form = formFrom(inbox)
    expect(form.signatureSecret).toBe('')
    expect(toRequest(form, true)).not.toHaveProperty('signatureSecret')
    expect(toRequest({ ...form, signatureSecret: 'new' }, true).signatureSecret).toBe('new')
    expect(toRequest({ ...form, clearSecret: true, signatureSecret: 'ignored' }, true).signatureSecret).toBe('')
  })

  it("doesn't turn forwarding on without a URL", () => {
    expect(toRequest({ ...emptyForm(), name: 'x', forwardEnabled: true }, false).forwardEnabled).toBe(false)
  })

  it('sends the HMAC header only for HMAC', () => {
    const form = { ...emptyForm(), name: 'x', signatureScheme: 'GITHUB' as const, signatureHeader: 'X-Sig' }
    expect(toRequest(form, false).signatureHeader).toBe('')
    expect(toRequest({ ...form, signatureScheme: 'HMAC' }, false).signatureHeader).toBe('X-Sig')
  })

  it('checks what it can before a round trip', () => {
    expect(validate(emptyForm(), false)).toEqual({ name: 'Give the inbox a name' })
    const errors = validate(
      {
        ...emptyForm(),
        name: 'x',
        slug: 'Bad Slug',
        signatureScheme: 'HMAC',
        forwardUrl: 'ftp://x',
        maxRequests: 0,
        responseStatus: 100,
      },
      false,
    )
    expect(Object.keys(errors).sort()).toEqual(
      ['forwardUrl', 'maxRequests', 'responseStatus', 'signatureHeader', 'signatureSecret', 'slug'].sort(),
    )
  })

  it('accepts a saved secret, but not one being removed', () => {
    const form = formFrom(inbox)
    expect(validate(form, true)).toEqual({})
    expect(validate({ ...form, clearSecret: true }, true)).toHaveProperty('signatureSecret')
  })
})
