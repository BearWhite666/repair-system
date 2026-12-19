import { ref } from 'vue'

const key = 'bx_theme'
const system = window.matchMedia('(prefers-color-scheme: dark)')
export const dark = ref(false)

function apply(value: boolean) {
  dark.value = value
  document.documentElement.dataset.theme = value ? 'dark' : 'light'
  document.documentElement.classList.toggle('dark', value)
}

let preference: string | null = null
try {
  preference = localStorage.getItem(key)
} catch {
  // Use the system preference if storage is blocked.
}
apply(preference === 'dark' || (preference !== 'light' && system.matches))
system.addEventListener('change', (event) => {
  if (!preference) apply(event.matches)
})

export function toggleTheme() {
  apply(!dark.value)
  preference = document.documentElement.dataset.theme!
  try {
    localStorage.setItem(key, preference)
  } catch {
    // Keep the selection for this session.
  }
}
