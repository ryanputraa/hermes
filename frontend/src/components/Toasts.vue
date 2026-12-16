<script setup lang="ts">
import { dismiss, toasts } from '../lib/toast'
</script>

<template>
  <div class="toasts" role="status" aria-live="polite">
    <div v-for="t in toasts" :key="t.id" class="toast" :class="t.tone">
      <span>{{ t.text }}</span>
      <button type="button" class="close" aria-label="Dismiss" @click="dismiss(t.id)">×</button>
    </div>
  </div>
</template>

<style scoped>
.toasts {
  position: fixed; right: 1rem; bottom: 1rem; z-index: 50; display: grid; gap: 0.5rem;
  width: min(24rem, calc(100vw - 2rem));
}
.toast {
  display: flex; align-items: center; gap: 0.75rem; padding: 0.65rem 0.6rem 0.65rem 0.9rem;
  border-radius: var(--radius-sm); background: var(--raised); border: 1px solid var(--border);
  border-left: 4px solid var(--tone, var(--muted)); box-shadow: var(--shadow); font-size: 0.9rem;
}
.toast.good { --tone: var(--good); }
.toast.bad { --tone: var(--bad); }
.toast span { flex: 1; }
.close {
  border: 0; background: none; color: var(--muted); font-size: 1.2rem; line-height: 1; cursor: pointer;
  width: 1.75rem; height: 1.75rem; border-radius: 4px;
}
.close:hover { background: var(--surface); color: var(--text); }
</style>
