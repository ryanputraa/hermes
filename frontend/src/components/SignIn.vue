<script setup lang="ts">
import { nextTick, onMounted, ref } from 'vue'
import { api, setToken } from '../lib/api'

const emit = defineEmits<{ signedIn: [] }>()
const props = defineProps<{ expired?: boolean }>()

const token = ref('')
const error = ref(props.expired ? 'The saved token stopped working. Sign in again.' : '')
const busy = ref(false)
const input = ref<HTMLInputElement>()

onMounted(() => nextTick(() => input.value?.focus()))

async function submit() {
  const value = token.value.trim()
  if (!value) {
    error.value = 'Paste the admin token'
    return
  }
  busy.value = true
  error.value = ''
  try {
    if (await api.checkToken(value)) {
      setToken(value)
      emit('signedIn')
    } else {
      error.value = "That token didn't work"
    }
  } catch {
    error.value = "Couldn't reach the server"
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <main id="main" class="container narrow signin">
    <form class="card stack" novalidate @submit.prevent="submit">
      <div class="stack intro">
        <h1>Sign in</h1>
        <p class="muted">
          Use the admin token Hermes was started with (<code>HERMES_ADMIN_TOKEN</code>). If none was set, Hermes made one
          and printed it in its log at startup.
        </p>
      </div>
      <div class="field">
        <label for="token">Admin token</label>
        <input
          id="token"
          ref="input"
          v-model="token"
          type="password"
          autocomplete="current-password"
          spellcheck="false"
          :aria-invalid="!!error"
          :aria-describedby="error ? 'token-error token-hint' : 'token-hint'"
        />
        <p id="token-hint" class="hint">Kept in this browser tab only, until you close it or sign out.</p>
        <p v-if="error" id="token-error" class="error-text" role="alert">{{ error }}</p>
      </div>
      <div class="row">
        <button class="btn primary" type="submit" :disabled="busy">{{ busy ? 'Checking…' : 'Sign in' }}</button>
      </div>
    </form>
  </main>
</template>

<style scoped>
.signin { max-width: 460px; padding-top: 12vh; }
.intro { gap: 0.5rem; }
</style>
