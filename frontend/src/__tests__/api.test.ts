import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { api, ApiError, getToken, onSignedOut, setToken } from '../lib/api'
import { respond } from './fixtures'

describe('api', () => {
  const fetchMock = vi.fn()

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchMock)
    sessionStorage.clear()
    localStorage.clear()
  })
  afterEach(() => {
    vi.unstubAllGlobals()
    fetchMock.mockReset()
  })

  it('keeps the token in session storage only', () => {
    setToken('s3cret')
    expect(sessionStorage.getItem('hermes.token')).toBe('s3cret')
    expect(localStorage.length).toBe(0)
    setToken(null)
    expect(getToken()).toBeNull()
  })

  it('sends the token as a bearer header and JSON bodies as JSON', async () => {
    setToken('s3cret')
    fetchMock.mockResolvedValue(respond(201, { id: 1 }))
    await api.createInbox({ name: 'x' })
    const [url, init] = fetchMock.mock.calls[0]!
    expect(url).toBe('/api/inboxes')
    expect(init.method).toBe('POST')
    expect(init.body).toBe('{"name":"x"}')
    const headers = init.headers as Headers
    expect(headers.get('Authorization')).toBe('Bearer s3cret')
    expect(headers.get('Content-Type')).toBe('application/json')
  })

  it('pages requests with before and limit', async () => {
    fetchMock.mockResolvedValue(respond(200, []))
    await api.requests(4, 120, 25)
    expect(fetchMock.mock.calls[0]![0]).toBe('/api/inboxes/4/requests?limit=25&before=120')
  })

  it('handles empty answers', async () => {
    fetchMock.mockResolvedValue(new Response(null, { status: 204 }))
    await expect(api.deleteRequest(9)).resolves.toBeUndefined()
  })

  it('turns errors into ApiError with the field messages', async () => {
    fetchMock.mockResolvedValue(respond(400, { error: 'invalid input', fields: { slug: 'taken' } }))
    const e = await api.createInbox({ name: 'x' }).catch((e: unknown) => e)
    expect(e).toBeInstanceOf(ApiError)
    expect((e as ApiError).status).toBe(400)
    expect((e as ApiError).fields).toEqual({ slug: 'taken' })
  })

  it('copes with error answers that are not JSON', async () => {
    fetchMock.mockResolvedValue(new Response('<html>bad gateway</html>', { status: 502, statusText: 'Bad Gateway' }))
    await expect(api.inboxes()).rejects.toMatchObject({ status: 502, message: 'Bad Gateway' })
  })

  it('forgets a token the server turns away and says so', async () => {
    setToken('old')
    const listener = vi.fn()
    const stop = onSignedOut(listener)
    fetchMock.mockResolvedValue(respond(401, { error: 'missing or wrong admin token' }))
    await expect(api.inboxes()).rejects.toMatchObject({ status: 401 })
    expect(getToken()).toBeNull()
    expect(listener).toHaveBeenCalledOnce()
    stop()
  })

  it("doesn't sign out a newer token because of an older request", async () => {
    setToken('old')
    const listener = vi.fn()
    const stop = onSignedOut(listener)
    let answer!: (r: Response) => void
    fetchMock.mockReturnValue(new Promise<Response>((r) => (answer = r)))
    const pending = api.inboxes().catch(() => undefined)
    setToken('new')
    answer(respond(401, { error: 'no' }))
    await pending
    expect(getToken()).toBe('new')
    expect(listener).not.toHaveBeenCalled()
    stop()
  })

  it('checks a token without keeping it', async () => {
    fetchMock.mockResolvedValueOnce(respond(200, { ok: true })).mockResolvedValueOnce(respond(401, {}))
    await expect(api.checkToken('good')).resolves.toBe(true)
    await expect(api.checkToken('bad')).resolves.toBe(false)
    expect(fetchMock.mock.calls[0]![1].headers).toEqual({ Authorization: 'Bearer good' })
    expect(getToken()).toBeNull()
  })

  it('puts the token in the stream URL, encoded', () => {
    setToken('a b&c')
    expect(api.streamUrl(7)).toBe('/api/inboxes/7/stream?token=a%20b%26c')
  })

  it('asks for a replay to another URL only when given one', async () => {
    fetchMock.mockImplementation(async () => respond(200, { ok: true }))
    await api.replay(5)
    await api.replay(5, 'http://localhost:4000/hook')
    expect(fetchMock.mock.calls[0]![1].body).toBe('{}')
    expect(fetchMock.mock.calls[1]![1].body).toBe('{"url":"http://localhost:4000/hook"}')
  })
})
