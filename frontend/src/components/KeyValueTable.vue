<script setup lang="ts">
import type { Header } from '../lib/types'

defineProps<{ rows: Header[]; caption: string }>()
</script>

<template>
  <table class="kv">
    <caption class="sr-only">{{ caption }}</caption>
    <tbody>
      <tr v-for="(row, i) in rows" :key="i">
        <th scope="row">{{ row.name }}</th>
        <td>{{ row.value }}</td>
      </tr>
    </tbody>
  </table>
</template>
