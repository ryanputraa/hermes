import { ref } from 'vue'

export interface Toast {
  id: number
  text: string
  tone: 'good' | 'bad' | 'neutral'
}

export const toasts = ref<Toast[]>([])
let next = 1

/** Shows a short message in the corner, read out by screen readers, gone after a few seconds. */
export function toast(text: string, tone: Toast['tone'] = 'neutral', ms = 4000): void {
  const id = next++
  toasts.value = [...toasts.value.slice(-3), { id, text, tone }]
  setTimeout(() => dismiss(id), ms)
}

export function dismiss(id: number): void {
  toasts.value = toasts.value.filter((t) => t.id !== id)
}
