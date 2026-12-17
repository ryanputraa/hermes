<script setup lang="ts">
import { computed, nextTick, onMounted, ref } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import Icon from '../components/Icon.vue'
import { api, ApiError } from '../lib/api'
import { emptyForm, formFrom, schemeHelp, toRequest, validate, type InboxForm } from '../lib/inboxForm'
import { inboxUrl, schemeLabels } from '../lib/format'
import { toast } from '../lib/toast'
import type { Inbox, SignatureScheme } from '../lib/types'

const props = defineProps<{ id?: number }>()
const router = useRouter()

const editing = computed(() => props.id !== undefined)
const inbox = ref<Inbox | null>(null)
const form = ref<InboxForm>(emptyForm())
const errors = ref<Record<string, string>>({})
const formError = ref('')
const loadError = ref('')
const saving = ref(false)
const showSecret = ref(false)
const schemes = Object.keys(schemeLabels) as SignatureScheme[]
const secretSaved = computed(() => !!inbox.value?.signatureSecretSet)

onMounted(async () => {
  if (!editing.value) return
  try {
    inbox.value = await api.inbox(props.id!)
    form.value = formFrom(inbox.value)
  } catch (e) {
    loadError.value = e instanceof ApiError && e.status === 404 ? 'There is no such inbox.' : "Couldn't load the inbox."
  }
})

const describedBy = (field: string, hint = true) =>
  [errors.value[field] ? `${field}-error` : '', hint ? `${field}-hint` : ''].filter(Boolean).join(' ') || undefined

async function focusFirstError() {
  await nextTick()
  const first = Object.keys(errors.value)[0]
  if (first) document.getElementById(first)?.focus()
}

async function save() {
  formError.value = ''
  errors.value = validate(form.value, secretSaved.value)
  if (Object.keys(errors.value).length) {
    formError.value = 'Some fields need another look.'
    return focusFirstError()
  }
  saving.value = true
  try {
    const body = toRequest(form.value, editing.value)
    const saved = editing.value ? await api.updateInbox(props.id!, body) : await api.createInbox(body)
    toast(editing.value ? 'Inbox saved' : 'Inbox made', 'good')
    router.push(`/i/${saved.id}`)
  } catch (e) {
    if (e instanceof ApiError && Object.keys(e.fields).length) {
      errors.value = e.fields
      formError.value = 'The server turned some fields down.'
      focusFirstError()
    } else {
      formError.value = e instanceof ApiError ? e.message : "Couldn't reach the server."
    }
  } finally {
    saving.value = false
  }
}

async function clearRequests() {
  if (!inbox.value || !confirm(`Delete all ${inbox.value.requestCount} stored requests in “${inbox.value.name}”? The inbox stays.`)) return
  try {
    const { deleted } = await api.clearInbox(inbox.value.id)
    inbox.value = { ...inbox.value, requestCount: 0 }
    toast(`Deleted ${deleted} requests`, 'good')
  } catch (e) {
    toast(e instanceof ApiError ? e.message : "Couldn't delete the requests", 'bad')
  }
}

async function deleteInbox() {
  if (!inbox.value || !confirm(`Delete “${inbox.value.name}” and everything it stored? Senders will get 404 from now on.`)) return
  try {
    await api.deleteInbox(inbox.value.id)
    toast('Inbox deleted', 'good')
    router.push('/')
  } catch (e) {
    toast(e instanceof ApiError ? e.message : "Couldn't delete the inbox", 'bad')
  }
}
</script>

<template>
  <main id="main" class="container narrow stack">
    <RouterLink :to="editing ? `/i/${id}` : '/'" class="back"><Icon name="back" />{{ editing ? 'Back to inbox' : 'Inboxes' }}</RouterLink>
    <h1>{{ editing ? 'Inbox settings' : 'New inbox' }}</h1>

    <div v-if="loadError" class="banner bad" role="alert">{{ loadError }}</div>
    <div v-else-if="editing && !inbox" class="card stack" aria-busy="true">
      <div class="skeleton" style="width: 30%" /><div class="skeleton" style="height: 2.2rem" /><div class="skeleton" style="height: 2.2rem" />
    </div>

    <form v-else class="stack" novalidate @submit.prevent="save">
      <div v-if="formError" class="banner bad" role="alert">{{ formError }}</div>

      <fieldset class="card stack">
        <legend>Basics</legend>
        <div class="field">
          <label for="name">Name</label>
          <input id="name" v-model="form.name" type="text" maxlength="120" required :aria-invalid="!!errors.name" :aria-describedby="describedBy('name', false)" />
          <p v-if="errors.name" id="name-error" class="error-text">{{ errors.name }}</p>
        </div>
        <div v-if="!editing" class="field">
          <label for="slug">URL name <span class="muted">(optional)</span></label>
          <input id="slug" v-model="form.slug" type="text" maxlength="40" spellcheck="false" autocapitalize="none" placeholder="12 random characters" :aria-invalid="!!errors.slug" :aria-describedby="describedBy('slug')" />
          <p id="slug-hint" class="hint">
            The inbox URL will be <code>{{ inboxUrl(form.slug.trim() || 'k7m2xq9p4rtv') }}</code>. Anyone with it can
            send requests, so a random one is safer. It can't change later.
          </p>
          <p v-if="errors.slug" id="slug-error" class="error-text">{{ errors.slug }}</p>
        </div>
        <div v-else class="field">
          <span class="label">URL</span>
          <code class="readonly">{{ inboxUrl(form.slug) }}</code>
        </div>
      </fieldset>

      <fieldset class="card stack">
        <legend>Signature check</legend>
        <div class="field">
          <label for="signatureScheme">Sender</label>
          <select id="signatureScheme" v-model="form.signatureScheme" aria-describedby="signatureScheme-hint">
            <option v-for="s in schemes" :key="s" :value="s">{{ schemeLabels[s] }}</option>
          </select>
          <p id="signatureScheme-hint" class="hint">{{ schemeHelp[form.signatureScheme] }}</p>
        </div>
        <template v-if="form.signatureScheme !== 'NONE'">
          <div class="field">
            <label for="signatureSecret">Signing secret</label>
            <div class="row nowrap">
              <input
                id="signatureSecret"
                v-model="form.signatureSecret"
                :type="showSecret ? 'text' : 'password'"
                autocomplete="off"
                spellcheck="false"
                maxlength="512"
                :disabled="form.clearSecret"
                :placeholder="secretSaved ? 'Saved; type a new one to replace it' : ''"
                :aria-invalid="!!errors.signatureSecret"
                :aria-describedby="describedBy('signatureSecret')"
              />
              <button type="button" class="btn small" :aria-pressed="showSecret" @click="showSecret = !showSecret">
                {{ showSecret ? 'Hide' : 'Show' }}
              </button>
            </div>
            <p id="signatureSecret-hint" class="hint">Stored on the server and never shown again.</p>
            <p v-if="errors.signatureSecret" id="signatureSecret-error" class="error-text">{{ errors.signatureSecret }}</p>
            <label v-if="secretSaved" class="check">
              <input v-model="form.clearSecret" type="checkbox" />
              <span>Remove the saved secret</span>
            </label>
          </div>
          <div v-if="form.signatureScheme === 'HMAC'" class="field">
            <label for="signatureHeader">Signature header</label>
            <input id="signatureHeader" v-model="form.signatureHeader" type="text" spellcheck="false" placeholder="X-Signature" maxlength="200" :aria-invalid="!!errors.signatureHeader" :aria-describedby="describedBy('signatureHeader', false)" />
            <p v-if="errors.signatureHeader" id="signatureHeader-error" class="error-text">{{ errors.signatureHeader }}</p>
          </div>
        </template>
      </fieldset>

      <fieldset class="card stack">
        <legend>Forwarding</legend>
        <div class="field">
          <label for="forwardUrl">Forward to</label>
          <input id="forwardUrl" v-model="form.forwardUrl" type="url" spellcheck="false" placeholder="http://localhost:3000/webhooks" maxlength="2048" :aria-invalid="!!errors.forwardUrl" :aria-describedby="describedBy('forwardUrl')" />
          <p id="forwardUrl-hint" class="hint">
            Whatever follows the inbox URL is added: <code>/h/…/github?x=1</code> goes to <code>…/webhooks/github?x=1</code>.
            Failed tries are retried on network errors, 408, 429 and 5xx. Replay uses this URL even when forwarding is off.
          </p>
          <p v-if="errors.forwardUrl" id="forwardUrl-error" class="error-text">{{ errors.forwardUrl }}</p>
        </div>
        <label class="check">
          <input v-model="form.forwardEnabled" type="checkbox" />
          <span>Forward each request as it arrives</span>
        </label>
      </fieldset>

      <fieldset class="card stack">
        <legend>Keeping requests</legend>
        <div class="field">
          <label for="maxRequests">Keep the newest</label>
          <div class="row nowrap">
            <input id="maxRequests" v-model.number="form.maxRequests" type="number" min="1" max="10000" class="short" :aria-invalid="!!errors.maxRequests" :aria-describedby="describedBy('maxRequests')" />
            <span>requests</span>
          </div>
          <p id="maxRequests-hint" class="hint">Older ones are deleted as new ones arrive. Requests past the server's retention period go too.</p>
          <p v-if="errors.maxRequests" id="maxRequests-error" class="error-text">{{ errors.maxRequests }}</p>
        </div>
      </fieldset>

      <details class="card" :open="!!(errors.responseStatus || errors.responseContentType || errors.responseBody)">
        <summary><span class="legend">Reply to senders</span> <span class="muted small">{{ form.responseStatus }} {{ form.responseContentType }}</span></summary>
        <div class="stack reply">
          <p class="hint">What Hermes answers every sender with. Handy for testing how a sender deals with errors.</p>
          <div class="reply-grid">
            <div class="field">
              <label for="responseStatus">Status</label>
              <input id="responseStatus" v-model.number="form.responseStatus" type="number" min="200" max="599" :aria-invalid="!!errors.responseStatus" :aria-describedby="describedBy('responseStatus', false)" />
              <p v-if="errors.responseStatus" id="responseStatus-error" class="error-text">{{ errors.responseStatus }}</p>
            </div>
            <div class="field">
              <label for="responseContentType">Content type</label>
              <input id="responseContentType" v-model="form.responseContentType" type="text" spellcheck="false" maxlength="200" :aria-invalid="!!errors.responseContentType" :aria-describedby="describedBy('responseContentType', false)" />
              <p v-if="errors.responseContentType" id="responseContentType-error" class="error-text">{{ errors.responseContentType }}</p>
            </div>
          </div>
          <div class="field">
            <label for="responseBody">Body</label>
            <textarea id="responseBody" v-model="form.responseBody" maxlength="16384" spellcheck="false" :aria-invalid="!!errors.responseBody" :aria-describedby="describedBy('responseBody', false)" />
            <p v-if="errors.responseBody" id="responseBody-error" class="error-text">{{ errors.responseBody }}</p>
          </div>
        </div>
      </details>

      <div class="row">
        <button class="btn primary" type="submit" :disabled="saving">{{ saving ? 'Saving…' : editing ? 'Save' : 'Make inbox' }}</button>
        <RouterLink class="btn" :to="editing ? `/i/${id}` : '/'">Cancel</RouterLink>
      </div>
    </form>

    <section v-if="editing && inbox" class="card danger stack" aria-labelledby="danger-title">
      <h2 id="danger-title">Danger zone</h2>
      <div class="row">
        <p class="spacer">Delete the stored requests and keep the inbox and its URL.</p>
        <button type="button" class="btn danger" @click="clearRequests">Delete requests</button>
      </div>
      <div class="row">
        <p class="spacer">Delete the inbox, its URL and everything it stored.</p>
        <button type="button" class="btn danger" @click="deleteInbox"><Icon name="trash" />Delete inbox</button>
      </div>
    </section>
  </main>
</template>

<style scoped>
.back { display: inline-flex; align-items: center; gap: 0.3rem; font-size: 0.9rem; text-decoration: none; width: fit-content; }
.back svg { width: 1rem; height: 1rem; }
fieldset { margin: 0; min-width: 0; }
legend, .legend { font-weight: 700; font-size: 1rem; padding: 0; float: left; width: 100%; }
legend + * { clear: both; }
.nowrap { flex-wrap: nowrap; }
.short { max-width: 8rem; }
.readonly { padding: 0.45rem 0.6rem; border-radius: var(--radius-sm); background: var(--bg); border: 1px solid var(--border); overflow-wrap: anywhere; }
summary { cursor: pointer; }
summary .legend { float: none; width: auto; }
.reply { margin-top: 0.9rem; }
.reply-grid { display: grid; grid-template-columns: 8rem 1fr; gap: 0.9rem; }
@media (max-width: 480px) { .reply-grid { grid-template-columns: 1fr; } }
.danger { border-color: color-mix(in srgb, var(--bad) 40%, var(--border)); }
.danger .row { flex-wrap: wrap; gap: 0.75rem; }
.danger p { min-width: 14rem; }
</style>
