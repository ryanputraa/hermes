<script setup lang="ts">
import { computed } from 'vue'
import Icon from './Icon.vue'
import { nextTheme, setTheme, theme } from '../lib/theme'

const labels = { system: 'Theme: system', light: 'Theme: light', dark: 'Theme: dark' } as const
const icons = { system: 'monitor', light: 'sun', dark: 'moon' } as const
const label = computed(() => `${labels[theme.value]}. Switch to ${nextTheme(theme.value)}`)
</script>

<template>
  <button type="button" class="btn ghost small" :aria-label="label" :title="label" @click="setTheme(nextTheme(theme))">
    <Icon :name="icons[theme]" />
  </button>
</template>
