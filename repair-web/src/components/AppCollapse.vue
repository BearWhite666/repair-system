<script setup lang="ts">
defineProps<{ open: boolean }>()
</script>

<template>
  <div class="app-collapse" :data-open="open" :inert="!open" :aria-hidden="!open || undefined">
    <div class="app-collapse__clip"><slot /></div>
  </div>
</template>

<style src="./app-collapse.css"></style>
