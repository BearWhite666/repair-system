<script setup lang="ts">
import { Icon } from '@iconify/vue'
import { ref, nextTick } from 'vue'
import { dark, toggleTheme } from '@/theme'

const glyph = ref<HTMLElement>()
const moving = ref(false)

async function change() {
  if (moving.value) return
  const node = glyph.value
  if (!node?.animate || window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
    toggleTheme()
    return
  }
  moving.value = true
  const duration = parseFloat(getComputedStyle(node).getPropertyValue('--bx-duration-orbit'))
  const arc = (from: number, to: number) =>
    node
      .animate(
        [from, to].map((angle) => ({
          transform: 'rotate(' + angle + 'deg)',
          opacity: angle ? 0 : 1,
        })),
        { duration, easing: from ? 'ease-out' : 'ease-in' },
      )
      .finished.catch(() => undefined)
  try {
    await arc(0, 87)
    toggleTheme()
    await nextTick()
    await arc(-87, 0)
  } finally {
    moving.value = false
  }
}
</script>
<template>
  <button
    type="button"
    :aria-disabled="moving"
    :aria-label="dark ? '切换到亮色' : '切换到暗色'"
    class="grid h-touch w-touch shrink-0 place-items-center overflow-hidden rounded-full text-ink-secondary hover:bg-surface-sunken md:h-tool md:w-tool"
    @click="change"
  >
    <span ref="glyph" class="origin-[50%_150%]"
      ><Icon :icon="dark ? 'ph:moon' : 'ph:sun'" width="22" height="22" aria-hidden="true"
    /></span>
  </button>
</template>
