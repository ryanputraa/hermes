<script setup lang="ts">
import { RouterLink } from 'vue-router'
import ForwardBadge from './ForwardBadge.vue'
import SignatureBadge from './SignatureBadge.vue'
import { ago, bytes, dateTime, pathWithQuery } from '../lib/format'
import type { RequestSummary } from '../lib/types'

defineProps<{
  inboxId: number
  requests: RequestSummary[]
  selected: number | null
  fresh: Set<number>
  now: number
  hasMore: boolean
  loadingMore: boolean
}>()
defineEmits<{ more: [] }>()
</script>

<template>
  <div class="list">
    <ul role="list" aria-label="Requests, newest first">
      <li v-for="r in requests" :key="r.id" :class="{ fresh: fresh.has(r.id) }">
        <RouterLink
          :to="`/i/${inboxId}/${r.id}`"
          class="item"
          :class="{ selected: r.id === selected }"
          :aria-current="r.id === selected ? 'true' : undefined"
        >
          <div class="line">
            <span class="method" :class="`m-${r.method.toLowerCase()}`">{{ r.method }}</span>
            <span class="path mono" :title="pathWithQuery(r.path, r.query)">{{ pathWithQuery(r.path, r.query) }}</span>
            <time class="time muted" :datetime="r.receivedAt" :title="dateTime(r.receivedAt)">{{ ago(r.receivedAt, now) }}</time>
          </div>
          <div class="line meta">
            <span class="size muted">{{ bytes(r.bodySize) }}<span v-if="r.truncated" class="cut" title="Body cut at the size limit"> (cut)</span></span>
            <SignatureBadge v-if="r.signatureStatus !== 'UNCHECKED'" :status="r.signatureStatus" />
            <ForwardBadge v-if="r.forward" :forward="r.forward" />
            <span class="spacer" />
            <span class="muted id">#{{ r.id }}</span>
          </div>
        </RouterLink>
      </li>
    </ul>
    <div v-if="hasMore" class="more">
      <button type="button" class="btn small" :disabled="loadingMore" @click="$emit('more')">
        {{ loadingMore ? 'Loading…' : 'Load older requests' }}
      </button>
    </div>
  </div>
</template>

<style scoped>
ul { list-style: none; margin: 0; padding: 0; }
li + li { border-top: 1px solid var(--border); }
.item {
  display: grid; gap: 0.35rem; padding: 0.65rem 0.85rem; color: var(--text); text-decoration: none;
  border-left: 3px solid transparent;
}
.item:hover { background: color-mix(in srgb, var(--surface) 60%, var(--border)); }
.item.selected { background: var(--accent-soft); border-left-color: var(--accent); }
.item:focus-visible { outline-offset: -2px; }
.line { display: flex; align-items: center; gap: 0.5rem; min-width: 0; }
.path { flex: 1; min-width: 0; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; font-size: 0.85rem; }
.time { font-size: 0.78rem; white-space: nowrap; font-variant-numeric: tabular-nums; }
.meta { gap: 0.4rem; flex-wrap: wrap; font-size: 0.78rem; }
.size { min-width: 3.6rem; font-variant-numeric: tabular-nums; }
.cut { color: var(--warn); }
.id { font-variant-numeric: tabular-nums; font-size: 0.75rem; }
.fresh .item { animation: arrive 1.6s ease-out; }
@keyframes arrive { from { background: color-mix(in srgb, var(--accent) 22%, transparent); } to { background: transparent; } }
.more { padding: 0.75rem; display: flex; justify-content: center; border-top: 1px solid var(--border); }
</style>
