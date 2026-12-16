<script setup lang="ts">
import { computed } from 'vue'
import { forwardLabel, forwardTone } from '../lib/format'
import type { ForwardStatus } from '../lib/types'

const props = defineProps<{ forward: ForwardStatus }>()
const label = computed(() => forwardLabel(props.forward))
const verb = computed(() => (props.forward.kind === 'REPLAY' ? 'Replayed' : 'Forwarded'))
const title = computed(() => {
  const f = props.forward
  if (f.state === 'sending') return 'Forwarding: sending now or waiting to retry'
  return `${verb.value}: ${f.statusCode ?? f.error ?? 'no answer'}${f.tries > 1 ? ` after ${f.tries} tries` : ''}`
})
</script>

<template>
  <span class="badge" :class="forwardTone(forward)" :title="title">
    <span class="arrow" aria-hidden="true">→</span>
    <span><span class="sr-only">{{ verb }} </span>{{ label }}</span>
  </span>
</template>

<style scoped>
.arrow { font-weight: 700; }
</style>
