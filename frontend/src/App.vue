<script setup lang="ts">
import { onBeforeUnmount, ref } from 'vue'
import { RouterLink, RouterView } from 'vue-router'
import Icon from './components/Icon.vue'
import SignIn from './components/SignIn.vue'
import ThemeToggle from './components/ThemeToggle.vue'
import Toasts from './components/Toasts.vue'
import { getToken, onSignedOut, setToken } from './lib/api'

const signedIn = ref(!!getToken())
const expired = ref(false)

const stop = onSignedOut(() => {
  expired.value = true
  signedIn.value = false
})
onBeforeUnmount(stop)

function signOut() {
  setToken(null)
  expired.value = false
  signedIn.value = false
}
</script>

<template>
  <a class="skip" href="#main">Skip to content</a>
  <header class="topbar">
    <div class="container bar">
      <RouterLink to="/" class="brand" aria-label="Hermes, all inboxes">
        <svg viewBox="0 0 32 32" aria-hidden="true">
          <rect width="32" height="32" rx="8" fill="#0b6e5f" />
          <path d="M7 11.5 16 17l9-5.5M7.5 10h17a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1h-17a1 1 0 0 1-1-1V11a1 1 0 0 1 1-1Z" fill="none" stroke="#fff" stroke-width="2" stroke-linejoin="round" />
        </svg>
        <span>Hermes</span>
      </RouterLink>
      <span class="spacer" />
      <ThemeToggle />
      <button v-if="signedIn" type="button" class="btn ghost small" @click="signOut">
        <Icon name="signout" />
        <span class="hide-narrow">Sign out</span>
        <span class="sr-only show-narrow">Sign out</span>
      </button>
    </div>
  </header>
  <SignIn v-if="!signedIn" :expired="expired" @signed-in="signedIn = true" />
  <RouterView v-else />
  <Toasts />
</template>

<style scoped>
.skip {
  position: absolute; left: 0.75rem; top: -3rem; z-index: 100; padding: 0.5rem 0.75rem;
  background: var(--raised); border: 1px solid var(--border); border-radius: var(--radius-sm);
}
.skip:focus { top: 0.75rem; }
.topbar { border-bottom: 1px solid var(--border); background: var(--bg); position: sticky; top: 0; z-index: 20; }
.bar { display: flex; align-items: center; gap: 0.5rem; padding-top: 0.6rem; padding-bottom: 0.6rem; }
.brand {
  display: inline-flex; align-items: center; gap: 0.55rem; color: var(--text); text-decoration: none;
  font-weight: 700; font-size: 1.1rem; letter-spacing: -0.01em;
}
.brand svg { width: 1.75rem; height: 1.75rem; }
@media (max-width: 480px) {
  .hide-narrow { display: none; }
}
@media (min-width: 481px) {
  .show-narrow { display: none; }
}
</style>
