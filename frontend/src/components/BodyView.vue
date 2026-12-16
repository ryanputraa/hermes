<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import CopyButton from './CopyButton.vue'
import Icon from './Icon.vue'
import KeyValueTable from './KeyValueTable.vue'
import { api, ApiError } from '../lib/api'
import { bodyBytes, formPairs, hexDump, isFormType, prettyJson, tokenizeJson } from '../lib/body'
import { bytes } from '../lib/format'
import { toast } from '../lib/toast'
import type { Body } from '../lib/types'

const props = defineProps<{
  requestId: number
  body: Body
  contentType: string | null
  bodySize: number
  truncated: boolean
}>()

type Mode = 'pretty' | 'raw' | 'hex'

/** Past this, pretty JSON is shown without colours, which keeps big payloads quick to draw. */
const COLOUR_LIMIT = 200 * 1024
const HEX_LIMIT = 64 * 1024

const isText = computed(() => props.body.encoding === 'utf8')
const pretty = computed(() => (isText.value ? prettyJson(props.body.content) : null))
const form = computed(() => (isText.value && isFormType(props.contentType) ? formPairs(props.body.content) : null))
const canPretty = computed(() => pretty.value !== null || (form.value !== null && form.value.length > 0))
const data = computed(() => bodyBytes(props.body))
const tokens = computed(() => (pretty.value && pretty.value.length <= COLOUR_LIMIT ? tokenizeJson(pretty.value) : null))
const hex = computed(() => (mode.value === 'hex' ? hexDump(data.value, HEX_LIMIT) : []))

function defaultMode(): Mode {
  if (!isText.value) return 'hex'
  return canPretty.value ? 'pretty' : 'raw'
}
const mode = ref<Mode>(defaultMode())
watch(() => props.requestId, () => (mode.value = defaultMode()))

const copyable = computed(() => (mode.value === 'pretty' && pretty.value ? pretty.value : props.body.content))

async function download() {
  try {
    const blob = await api.raw(props.requestId)
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `request-${props.requestId}.bin`
    a.click()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  } catch (e) {
    toast(e instanceof ApiError ? e.message : "Couldn't download the body", 'bad')
  }
}
</script>

<template>
  <div class="stack body">
    <div v-if="truncated" class="banner warn">
      Only the first {{ bytes(data.length) }} of {{ bytes(bodySize) }} were kept: the body was cut at the server's
      size limit. It can't be forwarded or replayed.
    </div>
    <p v-if="data.length === 0" class="muted empty">No body.</p>
    <template v-else>
      <div class="row toolbar">
        <div class="segmented" role="group" aria-label="Show the body as">
          <button type="button" :aria-pressed="mode === 'pretty'" :disabled="!canPretty" @click="mode = 'pretty'">Pretty</button>
          <button type="button" :aria-pressed="mode === 'raw'" @click="mode = 'raw'">{{ isText ? 'Raw' : 'Base64' }}</button>
          <button type="button" :aria-pressed="mode === 'hex'" @click="mode = 'hex'">Hex</button>
        </div>
        <span class="muted small">{{ bytes(data.length) }}<template v-if="!isText"> · binary</template></span>
        <span class="spacer" />
        <CopyButton v-if="mode !== 'hex'" :text="copyable" />
        <button type="button" class="btn small" @click="download"><Icon name="download" />Download</button>
      </div>

      <template v-if="mode === 'pretty' && pretty !== null">
        <pre v-if="tokens" class="code" tabindex="0" aria-label="Body, formatted JSON"><span v-for="(t, i) in tokens" :key="i" :class="`tok-${t.kind}`">{{ t.text }}</span></pre>
        <pre v-else class="code" tabindex="0" aria-label="Body, formatted JSON">{{ pretty }}</pre>
      </template>
      <div v-else-if="mode === 'pretty' && form" class="framed">
        <KeyValueTable :rows="form" caption="Form fields" />
      </div>
      <pre v-else-if="mode === 'raw'" class="code wrap" tabindex="0" aria-label="Body as it arrived">{{ body.content }}</pre>
      <template v-else-if="mode === 'hex'">
        <pre class="code hex" tabindex="0" aria-label="Body in hexadecimal"><template v-for="row in hex" :key="row.offset"><span class="off">{{ row.offset }}</span>  {{ row.hex }}  <span class="ascii">{{ row.ascii }}</span>
</template></pre>
        <p v-if="data.length > HEX_LIMIT" class="muted small">Showing the first {{ bytes(HEX_LIMIT) }}. Download the body for the rest.</p>
      </template>
    </template>
  </div>
</template>

<style scoped>
.body { gap: 0.75rem; }
.toolbar { gap: 0.6rem; }
.empty { padding: 0.5rem 0; }
.hex .off { color: var(--muted); }
.hex .ascii { color: var(--code-string); }
.framed { border: 1px solid var(--border); border-radius: var(--radius-sm); background: var(--bg); }
</style>
