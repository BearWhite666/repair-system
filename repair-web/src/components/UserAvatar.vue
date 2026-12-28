<script setup lang="ts">
import { computed } from 'vue'
const props = defineProps<{ name: string; identity: string | number; photo?: string; large?: boolean }>()
const tone = computed(
  () => Array.from(String(props.identity)).reduce((hash, c) => (hash * 31 + c.charCodeAt(0)) >>> 0, 0) % 5,
)
</script>
<template>
  <span
    class="bx-avatar overflow-hidden"
    :class="large ? '!h-16 !w-16 !text-title md:!h-20 md:!w-20' : ''"
    :data-tone="tone"
    aria-hidden="true"
  >
    <img v-if="photo" :src="photo" alt="" class="h-full w-full object-cover" />
    <template v-else>{{ Array.from(name.trim())[0] }}</template>
  </span>
</template>
