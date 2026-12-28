<script setup lang="ts">
defineProps<{ title: string; count?: number; countLabel?: string; description?: string; embedded?: boolean }>()
</script>

<template>
  <section v-if="embedded" class="min-w-0"><slot /></section>
  <main v-else class="min-w-0 p-4 md:p-page">
    <header class="mb-6 flex flex-wrap items-start justify-between gap-3">
      <div>
        <h1 :aria-label="title" class="flex items-center gap-3 text-display font-bold lg:text-page-title">
          {{ title
          }}<slot name="badge"
            ><span v-if="count !== undefined" class="directory-count" :title="countLabel">{{ count }}</span></slot
          >
        </h1>
        <p v-if="description" class="mt-2 text-body-sm text-ink-secondary">{{ description }}</p>
      </div>
      <div v-if="$slots.actions" class="page-actions flex flex-wrap items-center gap-3">
        <slot name="actions" />
      </div>
    </header>
    <slot />
  </main>
</template>

<style scoped>
.directory-count,
:slotted(.directory-count) {
  padding: var(--bx-space-segment-inset) var(--bx-space-picker-search-padding);
  border-radius: var(--bx-radius-pill);
  background: var(--bx-color-directory-count);
  color: var(--bx-text-caption);
  font-size: var(--bx-text-14);
  font-weight: var(--bx-font-semibold);
  line-height: var(--bx-leading-normal);
}

.page-actions :deep(.el-button) {
  height: var(--bx-space-10);
  padding-inline: var(--bx-space-4);
  border-radius: var(--bx-radius-pill);
  margin-inline-start: 0;
}
.page-actions :deep(.el-button > span) {
  gap: var(--bx-space-2);
}
.page-actions :deep(.el-button:not(.el-button--primary)) {
  background: var(--bx-color-directory-secondary);
  border: 0;
}
</style>
