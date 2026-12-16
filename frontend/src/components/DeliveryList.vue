<script setup lang="ts">
import { dateTime } from '../lib/format'
import type { Delivery } from '../lib/types'

defineProps<{ deliveries: Delivery[] }>()
</script>

<template>
  <p v-if="deliveries.length === 0" class="muted">Not sent anywhere yet. Forwarding and replays are logged here, one line per try.</p>
  <ol v-else class="tries" role="list">
    <li v-for="d in [...deliveries].reverse()" :key="d.id" class="try">
      <div class="row head">
        <span class="badge" :class="d.ok ? 'good' : 'bad'">
          {{ d.statusCode ?? (d.error?.startsWith('not sent') ? 'Not sent' : 'No answer') }}
        </span>
        <span class="kind">{{ d.kind === 'REPLAY' ? 'Replay' : 'Forward' }}<template v-if="d.kind === 'FORWARD' || d.attempt > 1">, try {{ d.attempt }}</template></span>
        <span class="muted small">{{ d.durationMs }} ms</span>
        <span class="spacer" />
        <time class="muted small" :datetime="d.deliveredAt">{{ dateTime(d.deliveredAt) }}</time>
      </div>
      <code class="target">{{ d.target }}</code>
      <p v-if="d.error" class="error-text">{{ d.error }}</p>
      <details v-if="d.responseSnippet">
        <summary class="small">Answer</summary>
        <pre class="code wrap snippet">{{ d.responseSnippet }}</pre>
      </details>
    </li>
  </ol>
</template>

<style scoped>
.tries { list-style: none; margin: 0; padding: 0; display: grid; gap: 0.6rem; }
.try { display: grid; gap: 0.35rem; padding: 0.7rem 0.85rem; border: 1px solid var(--border); border-radius: var(--radius-sm); background: var(--bg); }
.head { gap: 0.5rem; }
.kind { font-weight: 600; font-size: 0.88rem; }
.target { font-size: 0.8rem; color: var(--muted); overflow-wrap: anywhere; }
summary { cursor: pointer; color: var(--muted); }
.snippet { margin-top: 0.4rem; max-height: 16rem; }
</style>
