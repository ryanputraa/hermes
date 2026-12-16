<script setup lang="ts">
import { RouterLink } from 'vue-router'
import Icon from '../components/Icon.vue'
</script>

<template>
  <main id="main" class="container">
    <section class="card empty stack">
      <h1>Nothing here</h1>
      <p class="muted">That page doesn't exist. Webhook URLs live under <code>/h/</code>; this is the admin side.</p>
      <p><RouterLink class="btn" to="/"><Icon name="back" />All inboxes</RouterLink></p>
    </section>
  </main>
</template>
