import { onBeforeUnmount, ref, watch, type Ref } from 'vue'
import type { RequestSummary } from './types'

export type LiveState = 'connecting' | 'live' | 'reconnecting' | 'deleted'

export interface LiveHandlers {
  /** The stream is (re)connected: a good moment to reload anything missed while it was down. */
  onReady?: () => void
  onRequest?: (r: RequestSummary) => void
  onUpdate?: (r: RequestSummary) => void
  onDeleted?: () => void
  /** The server closed the stream for good (a 401 or 404, say); worth a normal request to learn why. */
  onClosed?: () => void
}

/** Something EventSource-shaped, so tests can hand in a fake. */
export type EventSourceFactory = (url: string) => EventSource

/**
 * Follows an inbox's live feed. The browser retries dropped streams by itself; when it gives up, this starts a
 * new one with a growing wait, up to 30 seconds.
 */
export function useLiveFeed(
  url: Ref<string | null>,
  handlers: LiveHandlers,
  create: EventSourceFactory = (u) => new EventSource(u),
) {
  const state = ref<LiveState>('connecting')
  let source: EventSource | null = null
  let retry: ReturnType<typeof setTimeout> | undefined
  let wait = 1000

  const parse = (e: Event) => JSON.parse((e as MessageEvent<string>).data) as RequestSummary

  function close() {
    clearTimeout(retry)
    source?.close()
    source = null
  }

  function open(target: string) {
    close()
    state.value = state.value === 'live' ? 'reconnecting' : state.value
    const es = create(target)
    source = es
    es.addEventListener('ready', () => {
      wait = 1000
      state.value = 'live'
      handlers.onReady?.()
    })
    es.addEventListener('request', (e) => handlers.onRequest?.(parse(e)))
    es.addEventListener('update', (e) => handlers.onUpdate?.(parse(e)))
    es.addEventListener('deleted', () => {
      close()
      state.value = 'deleted'
      handlers.onDeleted?.()
    })
    es.onerror = () => {
      if (source !== es || state.value === 'deleted') return
      state.value = 'reconnecting'
      if (es.readyState === 2 /* CLOSED */) {
        close()
        handlers.onClosed?.()
        retry = setTimeout(() => open(target), wait)
        wait = Math.min(wait * 2, 30_000)
      }
    }
  }

  watch(
    url,
    (u) => {
      if (u) {
        state.value = 'connecting'
        open(u)
      } else close()
    },
    { immediate: true },
  )
  onBeforeUnmount(close)

  return { state, close }
}
