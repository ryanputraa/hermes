<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import CopyButton from '../components/CopyButton.vue'
import Icon from '../components/Icon.vue'
import RequestDetail from '../components/RequestDetail.vue'
import RequestList from '../components/RequestList.vue'
import { api, ApiError } from '../lib/api'
import { inboxUrl, schemeLabels } from '../lib/format'
import { useLiveFeed } from '../lib/live'
import { keepNewest, mergeRequests } from '../lib/requests'
import type { Inbox, RequestSummary } from '../lib/types'

const props = defineProps<{ id: number; requestId: number | null }>()
const router = useRouter()

const PAGE = 50

const inbox = ref<Inbox | null>(null)
const requests = ref<RequestSummary[]>([])
const error = ref('')
const missing = ref(false)
const deleted = ref(false)
const hasMore = ref(false)
const loadingMore = ref(false)
const fresh = ref(new Set<number>())
const version = ref(0)
const now = ref(Date.now())

// Wide screens show the list and the open request side by side; phones show one at a time.
const wideQuery = window.matchMedia?.('(min-width: 900px)')
const wide = ref(wideQuery?.matches ?? true)
const onWide = (e: MediaQueryListEvent) => (wide.value = e.matches)
wideQuery?.addEventListener?.('change', onWide)

const ticker = setInterval(() => (now.value = Date.now()), 15_000)
onBeforeUnmount(() => {
  clearInterval(ticker)
  wideQuery?.removeEventListener?.('change', onWide)
})

const url = computed(() => (inbox.value ? inboxUrl(inbox.value.slug) : ''))
const example = computed(
  () => `curl -X POST '${url.value}/test' \\\n  -H 'Content-Type: application/json' \\\n  -d '{"hello":"world"}'`,
)

async function load() {
  inbox.value = null
  requests.value = []
  error.value = ''
  missing.value = false
  deleted.value = false
  try {
    const [i, page] = await Promise.all([api.inbox(props.id), api.requests(props.id, undefined, PAGE)])
    inbox.value = i
    requests.value = page
    hasMore.value = page.length === PAGE
    document.title = `${i.name} · Hermes`
    openNewestIfWide()
  } catch (e) {
    if (e instanceof ApiError && e.status === 404) missing.value = true
    else error.value = e instanceof ApiError ? e.message : "Couldn't reach the server"
  }
}

function openNewestIfWide() {
  const first = requests.value[0]
  if (wide.value && props.requestId === null && first) router.replace(`/i/${props.id}/${first.id}`)
}

async function loadMore() {
  const last = requests.value[requests.value.length - 1]
  if (!last) return
  loadingMore.value = true
  try {
    const page = await api.requests(props.id, last.id, PAGE)
    requests.value = mergeRequests(requests.value, page)
    hasMore.value = page.length === PAGE
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : "Couldn't load older requests"
  } finally {
    loadingMore.value = false
  }
}

function flash(id: number) {
  fresh.value = new Set(fresh.value).add(id)
  setTimeout(() => {
    const next = new Set(fresh.value)
    next.delete(id)
    fresh.value = next
  }, 2500)
}

const streamUrl = computed(() => (inbox.value && !deleted.value ? api.streamUrl(inbox.value.id) : null))
const { state: liveState } = useLiveFeed(streamUrl, {
  async onReady() {
    // Picks up whatever arrived while the stream was down.
    try {
      const page = await api.requests(props.id, undefined, PAGE)
      const oldest = page[page.length - 1]
      if (page.length === PAGE && oldest && oldest.id > (requests.value[0]?.id ?? 0)) {
        // A whole page or more came in meanwhile. Merging would leave a hole between it and the old list that
        // "older" never fills, so start over from the newest.
        requests.value = page
        hasMore.value = true
      } else {
        requests.value = mergeRequests(requests.value, page)
      }
      if (inbox.value) requests.value = keepNewest(requests.value, inbox.value.maxRequests)
    } catch {
      // The stream itself works; the next event will try again.
    }
  },
  onRequest(r) {
    if (r.inboxId !== props.id) return
    const known = requests.value.some((x) => x.id === r.id)
    requests.value = keepNewest(mergeRequests(requests.value, [r]), inbox.value?.maxRequests ?? Infinity)
    if (!known) {
      flash(r.id)
      if (inbox.value) inbox.value.requestCount = Math.min(inbox.value.requestCount + 1, inbox.value.maxRequests)
      if (requests.value.length === 1) openNewestIfWide()
    }
  },
  onUpdate(r) {
    if (r.inboxId !== props.id) return
    // Only refresh what's listed: an older request added out of turn would make "older" skip the ones between.
    if (requests.value.some((x) => x.id === r.id)) requests.value = mergeRequests(requests.value, [r])
    if (r.id === props.requestId) version.value++
  },
  onDeleted() {
    deleted.value = true
  },
  async onClosed() {
    try {
      await api.inbox(props.id)
    } catch (e) {
      if (e instanceof ApiError && e.status === 404) deleted.value = true
    }
  },
})

const liveLabel = computed(
  () => ({ connecting: 'Connecting…', live: 'Live', reconnecting: 'Reconnecting…', deleted: 'Stopped' })[liveState.value],
)

function onRequestDeleted(id: number) {
  const index = requests.value.findIndex((r) => r.id === id)
  requests.value = requests.value.filter((r) => r.id !== id)
  if (inbox.value) inbox.value.requestCount = Math.max(0, inbox.value.requestCount - 1)
  const next = requests.value[index] ?? requests.value[index - 1]
  router.replace(wide.value && next ? `/i/${props.id}/${next.id}` : `/i/${props.id}`)
}

watch(() => props.id, load)
onMounted(load)
onBeforeUnmount(() => (document.title = 'Hermes'))

const showList = computed(() => wide.value || props.requestId === null)
const showDetail = computed(() => props.requestId !== null)
</script>

<template>
  <main id="main" class="container stack">
    <div v-if="missing" class="card empty stack">
      <h1>Inbox not found</h1>
      <p class="muted">It may have been deleted.</p>
      <p><RouterLink class="btn" to="/"><Icon name="back" />All inboxes</RouterLink></p>
    </div>

    <div v-else-if="error && !inbox" class="banner bad" role="alert">
      <span>{{ error }}</span>
      <span class="spacer" />
      <button type="button" class="btn small" @click="load">Try again</button>
    </div>

    <template v-else-if="!inbox">
      <div class="stack" aria-busy="true" aria-label="Loading the inbox">
        <div class="skeleton" style="height: 1.8rem; width: 35%" />
        <div class="skeleton" style="height: 1rem; width: 60%" />
        <div class="skeleton" style="height: 14rem" />
      </div>
    </template>

    <template v-else>
      <header class="stack head">
        <div class="row">
          <RouterLink to="/" class="btn ghost small back"><Icon name="back" /><span>Inboxes</span></RouterLink>
          <span class="spacer" />
          <span class="live" :class="liveState" role="status" aria-live="polite">
            <span class="dot" aria-hidden="true" />{{ liveLabel }}
          </span>
          <RouterLink :to="`/i/${inbox.id}/settings`" class="btn small"><Icon name="gear" /><span>Settings</span></RouterLink>
        </div>
        <h1>{{ inbox.name }}</h1>
        <div class="row url-row">
          <code class="url">{{ url }}</code>
          <CopyButton :text="url" label="Copy URL" />
        </div>
        <div class="row badges">
          <span class="badge">{{ inbox.signatureScheme === 'NONE' ? 'No signature check' : schemeLabels[inbox.signatureScheme] }}</span>
          <span v-if="inbox.forwardUrl" class="badge" :class="inbox.forwardEnabled ? 'good' : ''">
            {{ inbox.forwardEnabled ? 'Forwarding to' : 'Forwarding paused:' }} {{ inbox.forwardUrl }}
          </span>
          <span class="badge">Keeps the newest {{ inbox.maxRequests }}</span>
          <span class="badge">Answers {{ inbox.responseStatus }}</span>
        </div>
      </header>

      <div v-if="deleted" class="banner bad" role="alert">
        This inbox was deleted. Nothing new will arrive here.
        <span class="spacer" />
        <RouterLink to="/" class="btn small">All inboxes</RouterLink>
      </div>
      <div v-if="error" class="banner bad" role="alert">{{ error }}</div>

      <section v-if="requests.length === 0 && requestId === null" class="card empty stack" aria-labelledby="empty-heading">
        <Icon name="inbox" class="empty-icon" />
        <h2 id="empty-heading">Waiting for the first request</h2>
        <p class="muted">Point a webhook at the URL above, or send one yourself. It shows up here as soon as it lands.</p>
        <div class="example">
          <pre class="code"><code>{{ example }}</code></pre>
          <CopyButton :text="example" label="Copy" />
        </div>
      </section>

      <div v-else class="split" :class="{ single: !wide }">
        <aside v-if="showList" class="pane list-pane" aria-label="Requests">
          <div class="pane-head">
            <h2>Requests</h2>
            <span class="muted small">{{ inbox.requestCount }} kept</span>
          </div>
          <p v-if="requests.length === 0" class="muted none">No requests kept.</p>
          <RequestList
            v-else
            :inbox-id="inbox.id"
            :requests="requests"
            :selected="requestId"
            :fresh="fresh"
            :now="now"
            :has-more="hasMore"
            :loading-more="loadingMore"
            @more="loadMore"
          />
        </aside>
        <div v-if="showDetail && requestId !== null" class="pane detail-pane">
          <RouterLink v-if="!wide" :to="`/i/${inbox.id}`" class="btn ghost small back"><Icon name="back" />All requests</RouterLink>
          <RequestDetail :id="requestId" :inbox="inbox" :version="version" :now="now" @deleted="onRequestDeleted" />
        </div>
        <div v-else-if="wide" class="pane detail-pane placeholder muted">Pick a request to see it here.</div>
      </div>
    </template>
  </main>
</template>

<style scoped>
.head { gap: 0.5rem; }
.head h1 { overflow-wrap: anywhere; }
.url-row { gap: 0.5rem; flex-wrap: nowrap; min-width: 0; }
.url {
  min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap;
  padding: 0.3rem 0.55rem; border: 1px solid var(--border); border-radius: var(--radius-sm); background: var(--surface);
}
.badges { gap: 0.4rem; }
.badges .badge { max-width: 100%; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.live { display: inline-flex; align-items: center; gap: 0.4rem; font-size: 0.85rem; color: var(--muted); }
.live .dot { width: 0.55rem; height: 0.55rem; border-radius: 50%; background: var(--warn); }
.live.live .dot { background: var(--good); box-shadow: 0 0 0 3px color-mix(in srgb, var(--good) 25%, transparent); }
.live.deleted .dot { background: var(--bad); }
.split { display: grid; grid-template-columns: minmax(18rem, 25rem) minmax(0, 1fr); gap: 1rem; align-items: start; }
.split.single { grid-template-columns: minmax(0, 1fr); }
.pane { background: var(--surface); border: 1px solid var(--border); border-radius: var(--radius); min-width: 0; }
.list-pane { position: sticky; top: 4.5rem; max-height: calc(100vh - 6rem); display: flex; flex-direction: column; overflow: hidden; }
.split.single .list-pane { position: static; max-height: none; }
.pane-head { display: flex; align-items: baseline; justify-content: space-between; padding: 0.7rem 0.9rem; border-bottom: 1px solid var(--border); }
.pane-head h2 { font-size: 0.95rem; }
.detail-pane { padding: 1rem; display: grid; gap: 0.75rem; }
.none { padding: 1rem 0.9rem; margin: 0; }
.placeholder { min-height: 12rem; place-items: center; }
.back { justify-self: start; }
.example { position: relative; width: 100%; max-width: 40rem; text-align: left; display: grid; gap: 0.5rem; justify-items: end; }
.example pre { width: 100%; margin: 0; }
@media (max-width: 480px) {
  .detail-pane { padding: 0.75rem; }
}
</style>
