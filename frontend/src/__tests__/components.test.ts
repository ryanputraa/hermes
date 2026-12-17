import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { RouterLinkStub, flushPromises, mount } from '@vue/test-utils'
import BodyView from '../components/BodyView.vue'
import DeliveryList from '../components/DeliveryList.vue'
import ForwardBadge from '../components/ForwardBadge.vue'
import RequestList from '../components/RequestList.vue'
import SignIn from '../components/SignIn.vue'
import ThemeToggle from '../components/ThemeToggle.vue'
import { getToken } from '../lib/api'
import { theme } from '../lib/theme'
import { respond, summary } from './fixtures'

const global = { stubs: { RouterLink: RouterLinkStub } }

describe('components', () => {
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

  describe('sign in', () => {
    it('keeps a token that works', async () => {
      fetchMock.mockResolvedValue(respond(200, { ok: true }))
      const wrapper = mount(SignIn)
      await wrapper.find('#token').setValue('  good-token ')
      await wrapper.find('form').trigger('submit')
      await flushPromises()
      expect(getToken()).toBe('good-token')
      expect(wrapper.emitted('signedIn')).toHaveLength(1)
    })

    it('says so when a token is wrong, and keeps nothing', async () => {
      fetchMock.mockResolvedValue(respond(401, {}))
      const wrapper = mount(SignIn)
      await wrapper.find('#token').setValue('bad')
      await wrapper.find('form').trigger('submit')
      await flushPromises()
      expect(wrapper.text()).toContain("That token didn't work")
      expect(wrapper.find('#token').attributes('aria-invalid')).toBe('true')
      expect(getToken()).toBeNull()
      expect(wrapper.emitted('signedIn')).toBeUndefined()
    })

    it('asks for a token before calling the server', async () => {
      const wrapper = mount(SignIn)
      await wrapper.find('form').trigger('submit')
      expect(wrapper.text()).toContain('Paste the admin token')
      expect(fetchMock).not.toHaveBeenCalled()
    })

    it('explains a token that stopped working', () => {
      expect(mount(SignIn, { props: { expired: true } }).text()).toContain('stopped working')
    })

    it('tells a network failure apart from a wrong token', async () => {
      fetchMock.mockRejectedValue(new TypeError('Failed to fetch'))
      const wrapper = mount(SignIn)
      await wrapper.find('#token').setValue('x')
      await wrapper.find('form').trigger('submit')
      await flushPromises()
      expect(wrapper.text()).toContain("Couldn't reach the server")
    })
  })

  describe('request list', () => {
    const props = {
      inboxId: 3,
      selected: 2,
      fresh: new Set([3]),
      now: Date.parse('2026-03-02T08:01:00Z'),
      hasMore: true,
      loadingMore: false,
    }

    it('shows method, path, verdict and forward state, and marks the open one', () => {
      const requests = [
        summary(3, {
          method: 'DELETE',
          path: '/a',
          query: 'x=1',
          signatureStatus: 'INVALID',
          forward: { state: 'failed', kind: 'FORWARD', tries: 3, statusCode: 503, error: null },
        }),
        summary(2, { truncated: true }),
      ]
      const wrapper = mount(RequestList, { props: { ...props, requests }, global })
      const items = wrapper.findAll('li')
      expect(items).toHaveLength(2)
      expect(items[0]!.classes()).toContain('fresh')
      expect(items[0]!.text()).toContain('DELETE')
      expect(items[0]!.text()).toContain('/a?x=1')
      expect(items[0]!.text()).toContain('Invalid')
      expect(items[0]!.text()).toContain('503 ×3')
      expect(items[0]!.text()).toContain('1m ago')
      expect(items[1]!.text()).toContain('cut')
      const links = wrapper.findAllComponents(RouterLinkStub)
      expect(links[0]!.props('to')).toBe('/i/3/3')
      expect(links[1]!.attributes('aria-current')).toBe('true')
      expect(links[0]!.attributes('aria-current')).toBeUndefined()
    })

    it('asks for older requests', async () => {
      const wrapper = mount(RequestList, { props: { ...props, requests: [summary(1)] }, global })
      await wrapper.find('button').trigger('click')
      expect(wrapper.emitted('more')).toHaveLength(1)
    })

    it('hides the button when there is nothing older', () => {
      const wrapper = mount(RequestList, { props: { ...props, hasMore: false, requests: [summary(1)] }, global })
      expect(wrapper.find('button').exists()).toBe(false)
    })
  })

  describe('body view', () => {
    const base = { requestId: 1, contentType: 'application/json', bodySize: 20, truncated: false }

    it('starts on pretty JSON, coloured, as text', () => {
      const wrapper = mount(BodyView, {
        props: { ...base, body: { encoding: 'utf8', content: '{"a":"<img src=x onerror=alert(1)>","b":2}' } },
      })
      const pre = wrapper.find('pre')
      expect(pre.text()).toContain('"a": "<img src=x onerror=alert(1)>"')
      expect(pre.find('img').exists()).toBe(false)
      expect(pre.find('.tok-key').text()).toBe('"a"')
      expect(pre.find('.tok-number').text()).toBe('2')
    })

    it('switches to raw and hex', async () => {
      const wrapper = mount(BodyView, { props: { ...base, body: { encoding: 'utf8', content: '{"a":1}' } } })
      const buttons = wrapper.findAll('.segmented button')
      await buttons.find((b) => b.text() === 'Raw')!.trigger('click')
      expect(wrapper.find('pre').text()).toBe('{"a":1}')
      await buttons.find((b) => b.text() === 'Hex')!.trigger('click')
      expect(wrapper.text()).toContain('7b 22 61 22 3a 31 7d')
    })

    it('opens binary bodies as hex', () => {
      const wrapper = mount(BodyView, {
        props: { ...base, contentType: 'image/png', body: { encoding: 'base64', content: 'iVBORw0KGgo=' } },
      })
      expect(wrapper.text()).toContain('89 50 4e 47 0d 0a 1a 0a')
      expect(wrapper.text()).toContain('.PNG....')
    })

    it('shows form bodies as a table', () => {
      const wrapper = mount(BodyView, {
        props: {
          ...base,
          contentType: 'application/x-www-form-urlencoded',
          body: { encoding: 'utf8', content: 'email=a%40b.example&plan=pro+yearly' },
        },
      })
      expect(wrapper.find('table').text()).toContain('a@b.example')
      expect(wrapper.find('table').text()).toContain('pro yearly')
    })

    it('says when the body was cut', () => {
      const wrapper = mount(BodyView, {
        props: { ...base, bodySize: 5_000_000, truncated: true, body: { encoding: 'utf8', content: 'abc' } },
      })
      expect(wrapper.find('.banner').text()).toContain('Only the first 3 B of 4.8 MB')
    })

    it('says when there is no body', () => {
      const wrapper = mount(BodyView, { props: { ...base, bodySize: 0, body: { encoding: 'utf8', content: '' } } })
      expect(wrapper.text()).toContain('No body')
    })
  })

  describe('badges and lists', () => {
    it('shows a forward in progress as busy', () => {
      const wrapper = mount(ForwardBadge, {
        props: { forward: { state: 'sending', kind: 'FORWARD', tries: 0, statusCode: null, error: null } },
      })
      expect(wrapper.text()).toContain('Sending')
      expect(wrapper.find('.badge').classes()).toContain('busy')
    })

    it('lists deliveries newest first with their answers', () => {
      const wrapper = mount(DeliveryList, {
        props: {
          deliveries: [
            { id: 1, requestId: 1, kind: 'FORWARD', target: 'http://t/', attempt: 1, statusCode: null, error: 'connection refused', durationMs: 3, responseSnippet: null, deliveredAt: '2026-03-02T08:00:00Z', ok: false },
            { id: 2, requestId: 1, kind: 'REPLAY', target: 'http://t/', attempt: 1, statusCode: 200, error: null, durationMs: 12, responseSnippet: '{"ok":true}', deliveredAt: '2026-03-02T08:05:00Z', ok: true },
          ],
        },
      })
      const items = wrapper.findAll('li')
      expect(items[0]!.text()).toContain('Replay')
      expect(items[0]!.text()).toContain('200')
      expect(items[0]!.text()).toContain('{"ok":true}')
      expect(items[1]!.text()).toContain('connection refused')
    })

    it('says when nothing was forwarded', () => {
      expect(mount(DeliveryList, { props: { deliveries: [] } }).text()).toContain('Not sent anywhere yet')
    })
  })

  it('cycles the theme and remembers it', async () => {
    theme.value = 'system'
    const wrapper = mount(ThemeToggle)
    await wrapper.find('button').trigger('click')
    expect(document.documentElement.dataset.theme).toBe('light')
    await wrapper.find('button').trigger('click')
    expect(document.documentElement.dataset.theme).toBe('dark')
    expect(localStorage.getItem('hermes.theme')).toBe('dark')
    await wrapper.find('button').trigger('click')
    expect(document.documentElement.dataset.theme).toBeUndefined()
    expect(localStorage.getItem('hermes.theme')).toBeNull()
  })
})
