import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { defineComponent, h, nextTick, ref } from 'vue'
import { mount } from '@vue/test-utils'
import { useLiveFeed, type LiveHandlers } from '../lib/live'
import { summary } from './fixtures'

/** Just enough of EventSource to drive the composable. */
class FakeSource {
  static all: FakeSource[] = []
  readyState = 0
  closed = false
  onerror: (() => void) | null = null
  private listeners = new Map<string, ((e: Event) => void)[]>()

  constructor(readonly url: string) {
    FakeSource.all.push(this)
  }
  addEventListener(type: string, fn: (e: Event) => void) {
    this.listeners.set(type, [...(this.listeners.get(type) ?? []), fn])
  }
  close() {
    this.closed = true
    this.readyState = 2
  }
  emit(type: string, data?: unknown) {
    const event = new MessageEvent(type, { data: data === undefined ? '' : JSON.stringify(data) })
    this.listeners.get(type)?.forEach((fn) => fn(event))
  }
  fail(closed: boolean) {
    this.readyState = closed ? 2 : 0
    this.onerror?.()
  }
}

function harness(url: string | null, handlers: LiveHandlers) {
  const target = ref(url)
  let feed!: ReturnType<typeof useLiveFeed>
  const wrapper = mount(
    defineComponent({
      setup() {
        feed = useLiveFeed(target, handlers, (u) => new FakeSource(u) as unknown as EventSource)
        return () => h('div')
      },
    }),
  )
  return { target, feed, wrapper }
}

describe('live feed', () => {
  beforeEach(() => {
    FakeSource.all = []
    vi.useFakeTimers()
  })
  afterEach(() => vi.useRealTimers())

  it('reports events and goes live on ready', () => {
    const onReady = vi.fn()
    const onRequest = vi.fn()
    const onUpdate = vi.fn()
    const { feed } = harness('/s', { onReady, onRequest, onUpdate })
    const source = FakeSource.all[0]!
    expect(feed.state.value).toBe('connecting')
    source.emit('ready')
    expect(feed.state.value).toBe('live')
    expect(onReady).toHaveBeenCalledOnce()
    source.emit('request', summary(1))
    source.emit('update', summary(1, { signatureStatus: 'INVALID' }))
    expect(onRequest).toHaveBeenCalledWith(summary(1))
    expect(onUpdate.mock.calls[0]![0].signatureStatus).toBe('INVALID')
  })

  it('lets the browser retry short drops by itself', () => {
    const { feed } = harness('/s', {})
    const source = FakeSource.all[0]!
    source.emit('ready')
    source.fail(false)
    expect(feed.state.value).toBe('reconnecting')
    vi.advanceTimersByTime(60_000)
    expect(FakeSource.all).toHaveLength(1)
    source.emit('ready')
    expect(feed.state.value).toBe('live')
  })

  it('opens a new stream with a growing wait when the browser gives up', () => {
    const onClosed = vi.fn()
    harness('/s', { onClosed })
    FakeSource.all[0]!.fail(true)
    expect(onClosed).toHaveBeenCalledOnce()
    vi.advanceTimersByTime(999)
    expect(FakeSource.all).toHaveLength(1)
    vi.advanceTimersByTime(1)
    expect(FakeSource.all).toHaveLength(2)
    FakeSource.all[1]!.fail(true)
    vi.advanceTimersByTime(1999)
    expect(FakeSource.all).toHaveLength(2)
    vi.advanceTimersByTime(1)
    expect(FakeSource.all).toHaveLength(3)
    // A good connection resets the wait.
    FakeSource.all[2]!.emit('ready')
    FakeSource.all[2]!.fail(true)
    vi.advanceTimersByTime(1000)
    expect(FakeSource.all).toHaveLength(4)
  })

  it('stops for good when the inbox is deleted', () => {
    const onDeleted = vi.fn()
    const { feed } = harness('/s', { onDeleted })
    const source = FakeSource.all[0]!
    source.emit('deleted')
    expect(feed.state.value).toBe('deleted')
    expect(source.closed).toBe(true)
    expect(onDeleted).toHaveBeenCalledOnce()
    vi.advanceTimersByTime(60_000)
    expect(FakeSource.all).toHaveLength(1)
  })

  it('follows the URL and closes on unmount', async () => {
    const { target, wrapper } = harness(null, {})
    expect(FakeSource.all).toHaveLength(0)
    target.value = '/a'
    await nextTick()
    target.value = '/b'
    await nextTick()
    expect(FakeSource.all.map((s) => s.url)).toEqual(['/a', '/b'])
    expect(FakeSource.all[0]!.closed).toBe(true)
    wrapper.unmount()
    expect(FakeSource.all[1]!.closed).toBe(true)
  })
})
