<script setup lang="ts">
import { ref } from 'vue'
import Icon from './Icon.vue'
import { copyText } from '../lib/clipboard'
import { toast } from '../lib/toast'

const props = withDefaults(defineProps<{ text: string | (() => string); label?: string; small?: boolean }>(), {
  label: 'Copy',
  small: true,
})
const copied = ref(false)

async function copy() {
  try {
    await copyText(typeof props.text === 'function' ? props.text() : props.text)
    copied.value = true
    setTimeout(() => (copied.value = false), 1500)
  } catch {
    toast("Couldn't copy; select the text and copy it yourself", 'bad')
  }
}
</script>

<template>
  <button type="button" class="btn" :class="{ small }" @click="copy">
    <Icon :name="copied ? 'check' : 'copy'" />
    <span>{{ copied ? 'Copied' : label }}</span>
  </button>
</template>
