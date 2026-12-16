<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import BodyView from './BodyView.vue'
import CopyButton from './CopyButton.vue'
import DeliveryList from './DeliveryList.vue'
import Icon from './Icon.vue'
import KeyValueTable from './KeyValueTable.vue'
import SignatureBadge from './SignatureBadge.vue'
import { api, ApiError } from '../lib/api'
import { formPairs } from '../lib/body'
import { toCurl } from '../lib/curl'
import { ago, bytes, dateTime, inboxUrl, pathWithQuery, schemeLabels } from '../lib/format'
import { toast } from '../lib/toast'
import type { Delivery, Inbox, RequestDetail } from '../lib/types'

const props = defineProps<{ id: number; inbox: Inbox; version: number; now: number }>()
const emit = defineEmits<{ deleted: [id: number] }>()

const detail = ref<RequestDetail | null>(null)
const error = ref('')
const tab = ref<'body' | 'headers' | 'query' | 'deliveries'>('body')
const sending = ref(false)
const replayOpen = ref(false)
const replayUrl = ref('')
const replayError = ref('')
const replayInput = ref<HTMLInputElement>()
const heading = ref<HTMLElement>()

async function load(quiet = false) {
  if (!quiet) {
    detail.value = null
    error.value = ''
  }
  try {
    const d = await api.request(props.id)
    if (d.id === props.id) detail.value = d
  } catch (e) {
    error.value = e instanceof ApiError && e.status === 404 ? 'This request is gone; it was deleted or trimmed.' : "Couldn't load the request."
  }
}

watch(
  () => props.id,
  async () => {
    replayOpen.value = false
    replayError.value = ''
    await load()
    await nextTick()
    // On phones the list and the detail are separate screens, so move focus to say where we are.
    if (window.matchMedia?.('(max-width: 899px)').matches) heading.value?.focus()
  },
  { immediate: true },
)
watch(() => props.version, () => load(true))

/** The URL the request was sent to, rebuilt from this page's origin. */
const arrivedAt = computed(() => {
  const d = detail.value
  return d ? inboxUrl(d.inboxSlug) + d.path + (d.query ? `?${d.query}` : '') : ''
})
const query = computed(() => formPairs(detail.value?.query ?? null))
const canForward = computed(() => !!props.inbox.forwardUrl)
const curl = () => (detail.value ? toCurl(detail.value, arrivedAt.value) : '')

function reported(d: Delivery, url?: string) {
  const where = url ? 'Replayed' : 'Re-forwarded'
  if (d.ok) toast(`${where}: ${d.statusCode} in ${d.durationMs} ms`, 'good')
  else toast(`${where}, but ${d.statusCode !== null ? `the target answered ${d.statusCode}` : d.error}`, 'bad')
}

async function replay(url?: string) {
  sending.value = true
  replayError.value = ''
  try {
    const d = await api.replay(props.id, url)
    reported(d, url)
    if (url) replayOpen.value = false
    tab.value = 'deliveries'
    await load(true)
  } catch (e) {
    const message = e instanceof ApiError ? (e.fields.url ?? e.message) : "Couldn't reach the server"
    if (url) replayError.value = message
    else toast(message, 'bad')
  } finally {
    sending.value = false
  }
}

async function openReplay() {
  replayOpen.value = !replayOpen.value
  if (replayOpen.value) {
    replayUrl.value ||= props.inbox.forwardUrl ?? 'http://localhost:3000/'
    await nextTick()
    replayInput.value?.focus()
  }
}

async function remove() {
  if (!confirm(`Delete request #${props.id}?`)) return
  try {
    await api.deleteRequest(props.id)
    toast('Request deleted', 'good')
    emit('deleted', props.id)
  } catch (e) {
    toast(e instanceof ApiError ? e.message : "Couldn't delete the request", 'bad')
  }
}

const tabs = computed(() => [
  { id: 'body', label: 'Body', count: null },
  { id: 'headers', label: 'Headers', count: detail.value?.headers.length ?? 0 },
  { id: 'query', label: 'Query', count: query.value.length },
  { id: 'deliveries', label: 'Deliveries', count: detail.value?.deliveries.length ?? 0 },
] as const)

function onTabKey(e: KeyboardEvent) {
  const ids = tabs.value.map((t) => t.id)
  const i = ids.indexOf(tab.value)
  const next = e.key === 'ArrowRight' ? ids[(i + 1) % ids.length] : e.key === 'ArrowLeft' ? ids[(i - 1 + ids.length) % ids.length] : null
  if (next) {
    tab.value = next
    nextTick(() => document.getElementById(`tab-${next}`)?.focus())
  }
}
</script>

<template>
  <section class="detail" aria-labelledby="detail-heading">
    <div v-if="error" class="banner bad" role="alert">{{ error }}</div>

    <div v-else-if="!detail" class="stack" aria-busy="true" aria-label="Loading the request">
      <div class="skeleton" style="height: 1.6rem; width: 60%" />
      <div class="skeleton" style="height: 4rem" />
      <div class="skeleton" style="height: 12rem" />
    </div>

    <div v-else class="stack">
      <header class="stack head">
        <h2 id="detail-heading" ref="heading" tabindex="-1" class="title">
          <span class="method" :class="`m-${detail.method.toLowerCase()}`">{{ detail.method }}</span>
          <span class="mono path">{{ pathWithQuery(detail.path, detail.query) }}</span>
        </h2>
        <dl class="facts">
          <div><dt>Received</dt><dd><time :datetime="detail.receivedAt">{{ dateTime(detail.receivedAt) }}</time> <span class="muted">({{ ago(detail.receivedAt, now) }})</span></dd></div>
          <div><dt>From</dt><dd class="mono">{{ detail.remoteAddr ?? 'unknown' }}</dd></div>
          <div><dt>Size</dt><dd>{{ bytes(detail.bodySize) }}<span v-if="detail.truncated" class="warn-text"> (cut)</span></dd></div>
          <div><dt>Type</dt><dd class="mono">{{ detail.contentType ?? 'none' }}</dd></div>
          <div><dt>Request</dt><dd class="mono">#{{ detail.id }}</dd></div>
        </dl>
      </header>

      <div class="signature" :class="detail.signatureStatus.toLowerCase()">
        <SignatureBadge :status="detail.signatureStatus" />
        <span v-if="detail.signatureStatus === 'UNCHECKED'" class="muted small">This inbox doesn't check signatures.</span>
        <span v-else class="small">
          <span class="muted">{{ schemeLabels[inbox.signatureScheme] }}:</span> {{ detail.signatureDetail }}
        </span>
      </div>

      <div class="row actions">
        <button
          type="button"
          class="btn primary"
          :disabled="sending || !canForward || detail.truncated"
          :title="!canForward ? 'Set a forward URL in the inbox settings first' : `Send it to ${inbox.forwardUrl}`"
          @click="replay()"
        >
          <Icon name="replay" />Re-forward
        </button>
        <button type="button" class="btn" :aria-expanded="replayOpen" aria-controls="replay-form" :disabled="detail.truncated" @click="openReplay">
          <Icon name="send" />Replay to…
        </button>
        <CopyButton :text="curl" label="Copy as curl" :small="false" />
        <span class="spacer" />
        <button type="button" class="btn ghost danger" @click="remove"><Icon name="trash" /><span>Delete</span></button>
      </div>

      <form v-if="replayOpen" id="replay-form" class="card replay" novalidate @submit.prevent="replay(replayUrl.trim())">
        <label for="replay-url" class="label">Send this request once to</label>
        <div class="row nowrap">
          <input id="replay-url" ref="replayInput" v-model="replayUrl" type="url" spellcheck="false" :aria-invalid="!!replayError" :aria-describedby="replayError ? 'replay-error replay-hint' : 'replay-hint'" />
          <button class="btn primary" type="submit" :disabled="sending || !replayUrl.trim()">{{ sending ? 'Sending…' : 'Send' }}</button>
        </div>
        <p id="replay-hint" class="hint">Used exactly as written; the request's own path and query aren't added. Method, headers and body are sent as they arrived.</p>
        <p v-if="replayError" id="replay-error" class="error-text" role="alert">{{ replayError }}</p>
      </form>

      <div class="tabs" role="tablist" aria-label="Request parts" @keydown="onTabKey">
        <button
          v-for="t in tabs"
          :id="`tab-${t.id}`"
          :key="t.id"
          type="button"
          role="tab"
          :aria-selected="tab === t.id"
          :aria-controls="`panel-${t.id}`"
          :tabindex="tab === t.id ? 0 : -1"
          @click="tab = t.id"
        >
          {{ t.label }}<span v-if="t.count !== null" class="count">{{ t.count }}</span>
        </button>
      </div>

      <div :id="`panel-${tab}`" role="tabpanel" :aria-labelledby="`tab-${tab}`" class="panel">
        <BodyView v-if="tab === 'body'" :request-id="detail.id" :body="detail.body" :content-type="detail.contentType" :body-size="detail.bodySize" :truncated="detail.truncated" />
        <div v-else-if="tab === 'headers'" class="stack">
          <div class="row"><span class="spacer" /><CopyButton :text="detail.headers.map((h) => `${h.name}: ${h.value}`).join('\n')" label="Copy all" /></div>
          <div class="framed"><KeyValueTable :rows="detail.headers" caption="Headers as they arrived" /></div>
        </div>
        <div v-else-if="tab === 'query'" class="stack">
          <p v-if="!detail.query" class="muted">No query string.</p>
          <template v-else>
            <code class="raw-query">?{{ detail.query }}</code>
            <div class="framed"><KeyValueTable :rows="query" caption="Query parameters, decoded" /></div>
          </template>
        </div>
        <DeliveryList v-else :deliveries="detail.deliveries" />
      </div>
    </div>
  </section>
</template>

<style scoped>
.detail { min-width: 0; }
.head { gap: 0.6rem; }
.title { display: flex; align-items: baseline; gap: 0.6rem; font-size: 1.05rem; min-width: 0; outline: none; }
.title .method { font-size: 0.8rem; flex: none; }
.path { font-size: 0.95rem; overflow-wrap: anywhere; }
.facts { display: flex; flex-wrap: wrap; gap: 0.35rem 1.4rem; margin: 0; font-size: 0.85rem; }
.facts div { display: flex; gap: 0.4rem; }
.facts dt { color: var(--muted); }
.facts dd { margin: 0; }
.facts dd.mono { font-size: 0.8rem; }
.warn-text { color: var(--warn); }
.signature {
  display: flex; align-items: center; gap: 0.6rem; flex-wrap: wrap; padding: 0.55rem 0.75rem;
  border-radius: var(--radius-sm); border: 1px solid var(--border); background: var(--bg);
}
.signature.invalid { border-color: color-mix(in srgb, var(--bad) 45%, var(--border)); }
.signature.missing { border-color: color-mix(in srgb, var(--warn) 45%, var(--border)); }
.actions { gap: 0.5rem; }
.replay { display: grid; gap: 0.45rem; background: var(--bg); }
.nowrap { flex-wrap: nowrap; }
.panel { min-width: 0; }
.framed { border: 1px solid var(--border); border-radius: var(--radius-sm); background: var(--bg); }
.raw-query { padding: 0.4rem 0.6rem; border: 1px solid var(--border); border-radius: var(--radius-sm); background: var(--bg); overflow-wrap: anywhere; }
@media (max-width: 480px) {
  .actions .btn span:last-child { display: inline; }
}
</style>
