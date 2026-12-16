<script setup lang="ts">
import { computed } from 'vue'
import { signatureLabels, signatureTone } from '../lib/format'
import type { SignatureStatus } from '../lib/types'

const props = defineProps<{ status: SignatureStatus }>()
const tone = computed(() => signatureTone(props.status))
</script>

<template>
  <span class="badge" :class="tone" :title="`Signature: ${signatureLabels[status]}`">
    <span class="dot" />
    <span><span class="sr-only">Signature </span>{{ signatureLabels[status] }}</span>
  </span>
</template>
