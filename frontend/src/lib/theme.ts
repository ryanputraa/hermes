import { ref } from 'vue'

export type Theme = 'system' | 'light' | 'dark'
const KEY = 'hermes.theme'

function stored(): Theme {
  const t = localStorage.getItem(KEY)
  return t === 'light' || t === 'dark' ? t : 'system'
}

export const theme = ref<Theme>(stored())

export function applyTheme(t: Theme = theme.value): void {
  const root = document.documentElement
  if (t === 'system') delete root.dataset.theme
  else root.dataset.theme = t
}

export function setTheme(t: Theme): void {
  theme.value = t
  if (t === 'system') localStorage.removeItem(KEY)
  else localStorage.setItem(KEY, t)
  applyTheme(t)
}

/** System, then light, then dark, then back to system. */
export function nextTheme(t: Theme): Theme {
  return t === 'system' ? 'light' : t === 'light' ? 'dark' : 'system'
}
