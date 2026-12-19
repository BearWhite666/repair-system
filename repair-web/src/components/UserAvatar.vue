<script setup lang="ts">
import { computed } from 'vue'
const props = defineProps<{ name: string; identity: string | number }>()
const tone = computed(
  () => Array.from(String(props.identity)).reduce((hash, c) => (hash * 31 + c.charCodeAt(0)) >>> 0, 0) % 5,
)
</script>
<template>
  <span class="bx-avatar" :data-tone="tone" aria-hidden="true">{{ Array.from(name.trim())[0] }}</span>
</template>
