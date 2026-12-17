import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import App from '../App.vue'
import { routes } from '../router'
import { setToken } from '../lib/api'
import { toasts } from '../lib/toast'
import type { Delivery } from '../lib/types'
import { detail, inbox, respond, summary } from './fixtures'

const copied: string[] = []
vi.mock('../lib/clipboard', () => ({ copyText: async (text: string) => void copied.push(text) }))

/** Minimal EventSource the inbox page can open. */
class FakeSource {
  static all: FakeSource[] = []
  readyState = 1
  onerror: (() => void) | null = null
  private listeners = new Map<string, ((e: Event) => void)[]>()
  constructor(readonly url: string) {
    FakeSource.all.push(this)
  }
  addEventListener(type: string, fn: (e: Event) => void) {
    this.listeners.set(type, [...(this.listeners.get(type) ?? []), fn])
  }
  close() {
    this.readyState = 2
  }
  emit(type: string, data?: unknown) {
    const event = new MessageEvent(type, { data: data === undefined ? '' : JSON.stringify(data) })
    this.listeners.get(type)?.forEach((fn) => fn(event))
  }
}

type Handler = (init: RequestInit, url: URL) => Response | Promise<Response>
let handlers: Record<string, Handler>
const calls: { method: string; path: string; body: unknown }[] = []

/** Answers a call with JSON. */
function route(key: string, body: unknown) {
  handlers[key] = () => respond(200, body)
}

/** Answers a call with whatever the handler makes. */
function on(key: string, handler: Handler) {
  handlers[key] = handler
}

async function fakeFetch(input: string, init: RequestInit = {}) {
  const url = new URL(input, 'http://hermes.test')
  const method = init.method ?? 'GET'
  calls.push({ method, path: url.pathname + url.search, body: init.body ? JSON.parse(String(init.body)) : undefined })
  const handler = handlers[`${method} ${url.pathname}`]
  return handler ? handler(init, url) : respond(404, { error: `no fake for ${method} ${url.pathname}` })
}

/** Lets lazy-loaded routes and their first requests finish. */
async function settle() {
  for (let i = 0; i < 5; i++) {
    await flushPromises()
    await new Promise((r) => setTimeout(r, 0))
  }
}

async function start(path: string) {
  const router = createRouter({ history: createMemoryHistory(), routes })
  await router.push(path)
  await router.isReady()
  const wrapper = mount(App, { global: { plugins: [router] }, attachTo: document.body })
  await settle()
  return { wrapper, router }
}

const delivery = (extra: Partial<Delivery> = {}): Delivery => ({
  id: 1,
  requestId: 2,
  kind: 'REPLAY',
  target: 'http://localhost:3000/webhooks',
  attempt: 1,
  statusCode: 200,
  error: null,
  durationMs: 14,
  responseSnippet: 'ok',
  deliveredAt: '2026-03-02T08:10:00Z',
  ok: true,
  ...extra,
})

describe('views', () => {
  beforeEach(() => {
    handlers = {}
    calls.length = 0
    copied.length = 0
    toasts.value = []
    FakeSource.all = []
    sessionStorage.clear()
    setToken('t0ken')
    vi.stubGlobal('fetch', vi.fn(fakeFetch))
    vi.stubGlobal('EventSource', FakeSource)
    vi.stubGlobal('confirm', vi.fn(() => true))
  })
  afterEach(() => {
    vi.unstubAllGlobals()
    document.body.innerHTML = ''
  })

  describe('app shell', () => {
    it('asks for the token first', async () => {
      setToken(null)
      const { wrapper } = await start('/')
      expect(wrapper.find('#token').exists()).toBe(true)
      expect(calls).toHaveLength(0)
    })

    it('goes back to sign in when the token stops working', async () => {
      on('GET /api/inboxes', () => respond(401, { error: 'missing or wrong admin token' }))
      const { wrapper } = await start('/')
      expect(wrapper.find('#token').exists()).toBe(true)
      expect(wrapper.text()).toContain('stopped working')
    })

    it('signs out', async () => {
      route('GET /api/inboxes', [])
      const { wrapper } = await start('/')
      await wrapper.findAll('button').find((b) => b.text().includes('Sign out'))!.trigger('click')
      expect(sessionStorage.getItem('hermes.token')).toBeNull()
      expect(wrapper.find('#token').exists()).toBe(true)
    })

    it('shows a not-found page for unknown paths', async () => {
      const { wrapper } = await start('/i/abc')
      expect(wrapper.text()).toContain('Nothing here')
    })
  })

  describe('inbox list', () => {
    it('shows each inbox with its URL, check and forwarding', async () => {
      route('GET /api/inboxes', [inbox, { ...inbox, id: 4, name: 'Quiet', slug: 'quiet-one', forwardUrl: null, forwardEnabled: false, signatureScheme: 'NONE', requestCount: 0 }])
      const { wrapper } = await start('/')
      const cards = wrapper.findAll('.grid > *')
      expect(cards).toHaveLength(2)
      expect(cards[0]!.text()).toContain('GitHub app')
      expect(cards[0]!.text()).toContain('/h/github-app')
      expect(cards[0]!.text()).toContain('localhost:3000/webhooks')
      expect(cards[1]!.text()).toContain('Not forwarding')
      await cards[0]!.findAll('button').find((b) => b.text().includes('Copy'))!.trigger('click')
      await flushPromises()
      expect(copied[0]).toMatch(/\/h\/github-app$/)
    })

    it('has a friendly empty state', async () => {
      route('GET /api/inboxes', [])
      const { wrapper } = await start('/')
      expect(wrapper.text()).toContain('No inboxes yet')
    })

    it('offers a retry when loading fails', async () => {
      let fail = true
      on('GET /api/inboxes', () => (fail ? respond(500, { error: 'boom' }) : respond(200, [])))
      const { wrapper } = await start('/')
      expect(wrapper.find('[role=alert]').text()).toContain('boom')
      fail = false
      await wrapper.find('[role=alert] button').trigger('click')
      await flushPromises()
      expect(wrapper.text()).toContain('No inboxes yet')
    })
  })

  describe('inbox form', () => {
    it('creates an inbox and opens it', async () => {
      on('POST /api/inboxes', () => respond(201, { ...inbox, id: 9 }))
      route('GET /api/inboxes/9', { ...inbox, id: 9 })
      route('GET /api/inboxes/9/requests', [])
      const { wrapper, router } = await start('/new')
      await wrapper.find('#name').setValue('Stripe test')
      await wrapper.find('#signatureScheme').setValue('STRIPE')
      await wrapper.find('#signatureSecret').setValue('whsec_abc')
      await wrapper.find('#forwardUrl').setValue('http://localhost:4242/hook')
      await wrapper.find('form').trigger('submit')
      await settle()
      const post = calls.find((c) => c.method === 'POST')!
      expect(post.body).toMatchObject({ name: 'Stripe test', signatureScheme: 'STRIPE', signatureSecret: 'whsec_abc', forwardUrl: 'http://localhost:4242/hook' })
      // The inbox page is loaded on first use, which can take a moment here.
      await vi.waitFor(() => expect(router.currentRoute.value.path).toBe('/i/9'))
    })

    it('checks fields before sending and moves focus to the first problem', async () => {
      const { wrapper } = await start('/new')
      await wrapper.find('#signatureScheme').setValue('HMAC')
      await wrapper.find('form').trigger('submit')
      await flushPromises()
      expect(calls.filter((c) => c.method === 'POST')).toHaveLength(0)
      expect(wrapper.find('#name').attributes('aria-invalid')).toBe('true')
      expect(wrapper.find('#name').attributes('aria-describedby')).toContain('name-error')
      expect(wrapper.find('#signatureHeader').attributes('aria-invalid')).toBe('true')
      expect(document.activeElement?.id).toBe('name')
    })

    it("shows the server's own field errors", async () => {
      on('POST /api/inboxes', () => respond(400, { error: 'invalid input', fields: { slug: 'slug already in use' } }))
      const { wrapper } = await start('/new')
      await wrapper.find('#name').setValue('x')
      await wrapper.find('#slug').setValue('taken-one')
      await wrapper.find('form').trigger('submit')
      await flushPromises()
      expect(wrapper.find('#slug-error').text()).toContain('already in use')
    })

    it('edits without sending the secret back, and can delete', async () => {
      route('GET /api/inboxes/3', inbox)
      on('PUT /api/inboxes/3', (init) => respond(200, { ...inbox, ...JSON.parse(String(init.body)) }))
      route('GET /api/inboxes/3/requests', [])
      on('DELETE /api/inboxes/3', () => new Response(null, { status: 204 }))
      route('GET /api/inboxes', [])
      const { wrapper, router } = await start('/i/3/settings')
      expect((wrapper.find('#name').element as HTMLInputElement).value).toBe('GitHub app')
      expect(wrapper.find('#slug').exists()).toBe(false)
      await wrapper.find('#maxRequests').setValue('50')
      await wrapper.find('form').trigger('submit')
      await flushPromises()
      const put = calls.find((c) => c.method === 'PUT')!
      expect(put.body).toMatchObject({ maxRequests: 50 })
      expect(put.body).not.toHaveProperty('signatureSecret')
      expect(put.body).not.toHaveProperty('slug')

      await router.push('/i/3/settings')
      await flushPromises()
      await wrapper.findAll('button').find((b) => b.text().includes('Delete inbox'))!.trigger('click')
      await flushPromises()
      expect(calls.some((c) => c.method === 'DELETE' && c.path === '/api/inboxes/3')).toBe(true)
      expect(router.currentRoute.value.path).toBe('/')
    })

    it('does nothing when the delete is not confirmed', async () => {
      vi.stubGlobal('confirm', vi.fn(() => false))
      route('GET /api/inboxes/3', inbox)
      const { wrapper } = await start('/i/3/settings')
      await wrapper.findAll('button').find((b) => b.text().includes('Delete inbox'))!.trigger('click')
      await flushPromises()
      expect(calls.some((c) => c.method === 'DELETE')).toBe(false)
    })
  })

  describe('inbox page', () => {
    function inboxWith(requests = [summary(2), summary(1, { method: 'GET', path: '/health' })]) {
      route('GET /api/inboxes/3', inbox)
      route('GET /api/inboxes/3/requests', requests)
      route('GET /api/requests/2', detail(2))
      route('GET /api/requests/1', detail(1, { method: 'GET', path: '/health', query: null, body: { encoding: 'utf8', content: '' }, bodySize: 0 }))
    }

    it('lists requests and opens the newest on a wide screen', async () => {
      inboxWith()
      const { wrapper, router } = await start('/i/3')
      expect(router.currentRoute.value.path).toBe('/i/3/2')
      await flushPromises()
      expect(wrapper.findAll('.list li')).toHaveLength(2)
      expect(wrapper.find('#detail-heading').text()).toContain('/push?ref=main&ref=dev')
      expect(wrapper.text()).toContain('signature matches')
      expect(FakeSource.all[0]!.url).toBe('/api/inboxes/3/stream?token=t0ken')
    })

    it('adds live requests to the top and shows the connection state', async () => {
      inboxWith()
      const { wrapper } = await start('/i/3/1')
      const source = FakeSource.all[0]!
      source.emit('ready')
      await flushPromises()
      expect(wrapper.find('.live').text()).toBe('Live')
      source.emit('request', summary(7, { path: '/new-one' }))
      await flushPromises()
      const items = wrapper.findAll('.list li')
      expect(items).toHaveLength(3)
      expect(items[0]!.text()).toContain('/new-one')
      expect(items[0]!.classes()).toContain('fresh')
      // A request for another inbox is not ours.
      source.emit('request', summary(8, { inboxId: 99 }))
      await flushPromises()
      expect(wrapper.findAll('.list li')).toHaveLength(3)
    })

    it('refreshes the open request when its forward state changes', async () => {
      inboxWith()
      const { wrapper } = await start('/i/3/2')
      route('GET /api/requests/2', detail(2, { deliveries: [delivery({ kind: 'FORWARD' })] }))
      FakeSource.all[0]!.emit('update', summary(2, { forward: { state: 'ok', kind: 'FORWARD', tries: 1, statusCode: 200, error: null } }))
      await flushPromises()
      expect(wrapper.find('.list li').text()).toContain('200')
      expect(wrapper.find('#tab-deliveries').text()).toContain('1')
    })

    it('shows a banner when the inbox is deleted elsewhere', async () => {
      inboxWith()
      const { wrapper } = await start('/i/3/2')
      FakeSource.all[0]!.emit('deleted')
      await flushPromises()
      expect(wrapper.text()).toContain('This inbox was deleted')
      expect(wrapper.find('.live').text()).toBe('Stopped')
    })

    it('shows how to send the first request when empty', async () => {
      inboxWith([])
      const { wrapper } = await start('/i/3')
      expect(wrapper.text()).toContain('Waiting for the first request')
      expect(wrapper.find('pre').text()).toContain("curl -X POST 'http://")
      expect(wrapper.find('pre').text()).toContain('/h/github-app/test')
    })

    it('says when the inbox does not exist', async () => {
      const { wrapper } = await start('/i/404')
      expect(wrapper.text()).toContain('Inbox not found')
    })

    it('loads older requests on demand', async () => {
      const page = Array.from({ length: 50 }, (_, i) => summary(100 - i))
      route('GET /api/inboxes/3', inbox)
      on('GET /api/inboxes/3/requests', (_init, url) => respond(200, url.searchParams.get('before') ? [summary(10)] : page))
      route('GET /api/requests/100', detail(100))
      const { wrapper } = await start('/i/3/100')
      await wrapper.findAll('button').find((b) => b.text().includes('older'))!.trigger('click')
      await flushPromises()
      expect(calls.some((c) => c.path === '/api/inboxes/3/requests?limit=50&before=51')).toBe(true)
      expect(wrapper.findAll('.list li')).toHaveLength(51)
    })
    it('leaves a live update for a request it has not loaded out of the list', async () => {
      const page = Array.from({ length: 50 }, (_, i) => summary(100 - i))
      route('GET /api/inboxes/3', inbox)
      on('GET /api/inboxes/3/requests', (_init, url) => respond(200, url.searchParams.get('before') ? [summary(50)] : page))
      route('GET /api/requests/100', detail(100))
      const { wrapper } = await start('/i/3/100')
      // An older request, below the loaded page, has been forwarded again.
      FakeSource.all[0]!.emit('update', summary(20, { forward: { state: 'ok', kind: 'REPLAY', tries: 1, statusCode: 200, error: null } }))
      await flushPromises()
      expect(wrapper.findAll('.list li')).toHaveLength(50)
      await wrapper.findAll('button').find((b) => b.text().includes('older'))!.trigger('click')
      await flushPromises()
      // Older requests still load from the bottom of the page, not from the updated one.
      expect(calls.some((c) => c.path === '/api/inboxes/3/requests?limit=50&before=51')).toBe(true)
    })
    it('starts the list over when more than a page arrived while the stream was down', async () => {
      let newest = 100
      route('GET /api/inboxes/3', inbox)
      on('GET /api/inboxes/3/requests', (_init, url) => {
        const before = Number(url.searchParams.get('before') ?? newest + 1)
        return respond(200, Array.from({ length: 50 }, (_, i) => summary(before - 1 - i)))
      })
      route('GET /api/requests/100', detail(100))
      const { wrapper } = await start('/i/3/100')
      const source = FakeSource.all[0]!
      source.emit('ready')
      await flushPromises()
      expect(wrapper.findAll('.list li')).toHaveLength(50)

      // Requests 101 to 200 came in while the connection was down.
      newest = 200
      source.emit('ready')
      await flushPromises()
      const items = wrapper.findAll('.list li')
      expect(items).toHaveLength(50)
      expect(items[0]!.text()).toContain('#200')
      await wrapper.findAll('button').find((b) => b.text().includes('older'))!.trigger('click')
      await flushPromises()
      expect(calls.some((c) => c.path === '/api/inboxes/3/requests?limit=50&before=151')).toBe(true)
    })
  })

  describe('request detail', () => {
    async function open() {
      route('GET /api/inboxes/3', inbox)
      route('GET /api/inboxes/3/requests', [summary(2), summary(1)])
      route('GET /api/requests/2', detail(2))
      route('GET /api/requests/1', detail(1))
      return start('/i/3/2')
    }

    it('shows headers and decoded query in tabs, with arrow keys moving between them', async () => {
      const { wrapper } = await open()
      const headersTab = wrapper.find('#tab-headers')
      expect(headersTab.text()).toContain('3')
      await wrapper.find('#tab-body').trigger('keydown', { key: 'ArrowRight' })
      expect(wrapper.find('#tab-headers').attributes('aria-selected')).toBe('true')
      expect(wrapper.find('[role=tabpanel]').text()).toContain('X-GitHub-Event')
      await wrapper.find('#tab-query').trigger('click')
      const panel = wrapper.find('[role=tabpanel]').text()
      expect(panel).toContain('ref')
      expect(panel).toContain('dev')
    })

    it('copies the request as curl, aimed at the inbox URL', async () => {
      const { wrapper } = await open()
      await wrapper.findAll('button').find((b) => b.text().includes('Copy as curl'))!.trigger('click')
      await flushPromises()
      expect(copied[0]).toMatch(/^curl -X POST 'http:\/\/[^']+\/h\/github-app\/push\?ref=main&ref=dev' -H 'Content-Type: application\/json'/)
    })

    it('re-forwards to the inbox target and reports the answer', async () => {
      route('POST /api/requests/2/replay', delivery())
      const { wrapper } = await open()
      route('GET /api/requests/2', detail(2, { deliveries: [delivery()] }))
      await wrapper.findAll('button').find((b) => b.text().includes('Re-forward'))!.trigger('click')
      await flushPromises()
      expect(calls.find((c) => c.path === '/api/requests/2/replay')!.body).toEqual({})
      expect(toasts.value[0]!.text).toContain('Re-forwarded: 200 in 14 ms')
      expect(wrapper.find('#tab-deliveries').attributes('aria-selected')).toBe('true')
      expect(wrapper.find('[role=tabpanel]').text()).toContain('Replay')
    })

    it('replays to another URL and shows URL errors next to the field', async () => {
      on('POST /api/requests/2/replay', (init) =>
        JSON.parse(String(init.body)).url === 'nope'
          ? respond(400, { error: 'invalid input', fields: { url: 'must be an http or https URL' } })
          : respond(200, delivery({ target: 'http://localhost:9999/x', statusCode: 500, ok: false })),
      )
      const { wrapper } = await open()
      await wrapper.findAll('button').find((b) => b.text().includes('Replay to'))!.trigger('click')
      const input = wrapper.find('#replay-url')
      expect((input.element as HTMLInputElement).value).toBe('http://localhost:3000/webhooks')
      await input.setValue('nope')
      await wrapper.find('#replay-form').trigger('submit')
      await flushPromises()
      expect(wrapper.find('#replay-error').text()).toContain('http or https')
      await input.setValue('http://localhost:9999/x')
      await wrapper.find('#replay-form').trigger('submit')
      await flushPromises()
      expect(toasts.value.at(-1)!.text).toContain('Replayed, but the target answered 500')
      expect(wrapper.find('#replay-form').exists()).toBe(false)
    })

    it("can't re-forward without a forward URL, or a cut body at all", async () => {
      route('GET /api/inboxes/3', { ...inbox, forwardUrl: null, forwardEnabled: false })
      route('GET /api/inboxes/3/requests', [summary(2)])
      route('GET /api/requests/2', detail(2, { truncated: true }))
      const { wrapper } = await start('/i/3/2')
      const button = (label: string) => wrapper.findAll('button').find((b) => b.text().includes(label))!
      expect(button('Re-forward').attributes('disabled')).toBeDefined()
      expect(button('Replay to').attributes('disabled')).toBeDefined()
    })

    it('deletes a request and moves on to the next one', async () => {
      on('DELETE /api/requests/2', () => new Response(null, { status: 204 }))
      const { wrapper, router } = await open()
      await wrapper.findAll('button').find((b) => b.text().includes('Delete'))!.trigger('click')
      await flushPromises()
      expect(router.currentRoute.value.path).toBe('/i/3/1')
      expect(wrapper.findAll('.list li')).toHaveLength(1)
    })

    it('says when the request is gone', async () => {
      route('GET /api/inboxes/3', inbox)
      route('GET /api/inboxes/3/requests', [])
      const { wrapper } = await start('/i/3/77')
      expect(wrapper.text()).toContain('This request is gone')
    })
  })
})
