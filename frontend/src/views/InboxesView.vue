<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import CopyButton from '../components/CopyButton.vue'
import Icon from '../components/Icon.vue'
import { api, ApiError } from '../lib/api'
import { ago, inboxUrl, schemeLabels } from '../lib/format'
import type { Inbox } from '../lib/types'

const inboxes = ref<Inbox[] | null>(null)
const error = ref('')

async function load() {
  error.value = ''
  try {
    inboxes.value = await api.inboxes()
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : "Couldn't reach the server"
  }
}

function host(url: string): string {
  try {
    const u = new URL(url)
    return u.host + (u.pathname === '/' ? '' : u.pathname)
  } catch {
    return url
  }
}

onMounted(load)
</script>

<template>
  <main id="main" class="container stack">
    <div class="row head">
      <h1>Inboxes</h1>
      <span class="spacer" />
      <RouterLink v-if="inboxes?.length" class="btn primary" to="/new"><Icon name="plus" />New inbox</RouterLink>
    </div>

    <div v-if="error" class="banner bad" role="alert">
      <span>{{ error }}</span>
      <span class="spacer" />
      <button type="button" class="btn small" @click="load">Try again</button>
    </div>

    <div v-else-if="inboxes === null" class="grid" aria-busy="true" aria-label="Loading inboxes">
      <div v-for="n in 3" :key="n" class="card skeleton-card">
        <div class="skeleton" style="width: 40%; height: 1.2rem" />
        <div class="skeleton" style="width: 75%" />
        <div class="skeleton" style="width: 55%" />
      </div>
    </div>

    <section v-else-if="inboxes.length === 0" class="card empty stack">
      <Icon name="inbox" class="empty-icon" />
      <h2>No inboxes yet</h2>
      <p class="muted">
        An inbox is a URL you hand to GitHub, Stripe or anything else that sends webhooks. Hermes keeps every request
        that arrives, checks its signature and can pass it on to your app.
      </p>
      <div><RouterLink class="btn primary" to="/new"><Icon name="plus" />Make your first inbox</RouterLink></div>
    </section>

    <ul v-else class="grid" role="list">
      <li v-for="inbox in inboxes" :key="inbox.id" class="card inbox">
        <div class="row title-row">
          <h2><RouterLink :to="`/i/${inbox.id}`" class="name">{{ inbox.name }}</RouterLink></h2>
          <span class="spacer" />
          <span class="count" :aria-label="`${inbox.requestCount} requests`">{{ inbox.requestCount }}</span>
        </div>
        <div class="row url-row">
          <code class="url" :title="inboxUrl(inbox.slug)">{{ inboxUrl(inbox.slug) }}</code>
          <CopyButton :text="inboxUrl(inbox.slug)" label="Copy URL" />
        </div>
        <div class="row meta">
          <span class="badge" :class="{ good: inbox.signatureScheme !== 'NONE' }">{{ schemeLabels[inbox.signatureScheme] }}</span>
          <span v-if="inbox.forwardEnabled && inbox.forwardUrl" class="badge busy" :title="inbox.forwardUrl">
            → {{ host(inbox.forwardUrl) }}
          </span>
          <span v-else class="badge">Not forwarding</span>
          <span class="spacer" />
          <span class="muted small">made {{ ago(inbox.createdAt) }}</span>
        </div>
      </li>
    </ul>
  </main>
</template>

<style scoped>
.head h1 { font-size: 1.6rem; }
.grid { list-style: none; margin: 0; padding: 0; display: grid; gap: 0.9rem; grid-template-columns: repeat(auto-fill, minmax(min(100%, 340px), 1fr)); }
.inbox { display: grid; grid-template-columns: minmax(0, 1fr); min-width: 0; gap: 0.7rem; position: relative; transition: border-color 0.12s; }
.inbox:hover { border-color: var(--border-strong); }
.name { color: var(--text); text-decoration: none; }
.name:hover { text-decoration: underline; }
/* The whole card opens the inbox, while the copy button stays its own target. */
.name::after { content: ''; position: absolute; inset: 0; border-radius: var(--radius); }
.url-row .btn, .meta .badge { position: relative; z-index: 1; }
.title-row { flex-wrap: nowrap; }
.title-row h2 { min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.count {
  font-variant-numeric: tabular-nums; font-weight: 700; font-size: 0.85rem; padding: 0.05rem 0.55rem;
  border-radius: 999px; background: var(--bg); border: 1px solid var(--border);
}
.url-row { flex-wrap: nowrap; }
.url {
  flex: 1; min-width: 0; padding: 0.35rem 0.55rem; border-radius: var(--radius-sm); background: var(--bg);
  border: 1px solid var(--border); white-space: nowrap; overflow: hidden; text-overflow: ellipsis;
}
.meta { gap: 0.4rem; }
.skeleton-card { display: grid; gap: 0.7rem; }
</style>
