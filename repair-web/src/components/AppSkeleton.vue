<script setup lang="ts">
type SkeletonVariant = 'table' | 'list' | 'detail' | 'dashboard' | 'text' | 'inline' | 'image'

withDefaults(
  defineProps<{
    variant?: SkeletonVariant
    label?: string
    rows?: number
    columns?: number
    framed?: boolean
  }>(),
  { variant: 'text', label: '正在加载…', rows: 4, columns: 4, framed: false },
)
</script>

<template>
  <div
    class="app-skeleton"
    :class="['app-skeleton--' + variant, framed && 'app-skeleton--framed']"
    role="status"
    :aria-label="label"
    aria-busy="true"
  >
    <span class="sr-only">{{ label }}</span>
    <el-skeleton animated aria-hidden="true">
      <template #template>
        <template v-if="variant === 'table'">
          <div class="app-skeleton__table-head app-skeleton__grid" :data-columns="columns">
            <el-skeleton-item v-for="cell in columns" :key="cell" variant="text" class="app-skeleton__cell" />
          </div>
          <div
            v-for="row in rows"
            :key="row"
            class="app-skeleton__table-row app-skeleton__grid"
            :data-columns="columns"
          >
            <div v-for="cell in columns" :key="cell" class="app-skeleton__table-cell">
              <el-skeleton-item variant="text" class="app-skeleton__cell" />
              <el-skeleton-item v-if="cell === 1" variant="text" class="app-skeleton__subline" />
            </div>
          </div>
        </template>
        <template v-else-if="variant === 'list'">
          <div v-for="row in rows" :key="row" class="app-skeleton__list-row">
            <el-skeleton-item variant="circle" class="app-skeleton__avatar" />
            <div class="app-skeleton__list-body">
              <el-skeleton-item variant="text" class="app-skeleton__line" />
              <el-skeleton-item variant="text" class="app-skeleton__subline" />
            </div>
            <el-skeleton-item variant="text" class="app-skeleton__end" />
          </div>
        </template>
        <template v-else-if="variant === 'detail'">
          <el-skeleton-item variant="h3" class="app-skeleton__title" />
          <div class="app-skeleton__detail-grid">
            <div v-for="row in rows" :key="row" class="app-skeleton__table-cell">
              <el-skeleton-item variant="text" class="app-skeleton__subline" />
              <el-skeleton-item variant="text" class="app-skeleton__line" />
            </div>
          </div>
          <el-skeleton-item variant="text" class="app-skeleton__line" />
          <el-skeleton-item variant="text" class="app-skeleton__subline" />
        </template>
        <template v-else-if="variant === 'dashboard'">
          <div class="mb-4 grid grid-cols-2 gap-kpi-gap lg:grid-cols-4">
            <div v-for="metric in 4" :key="metric" class="app-skeleton__panel">
              <el-skeleton-item variant="text" class="app-skeleton__subline" />
              <el-skeleton-item variant="h1" class="app-skeleton__metric" />
            </div>
          </div>
          <div class="grid grid-cols-1 gap-card-gap xl:grid-cols-2">
            <div class="app-skeleton__panel xl:col-span-2">
              <el-skeleton-item variant="h3" class="app-skeleton__title" />
              <el-skeleton-item variant="rect" class="app-skeleton__chart" />
            </div>
            <div class="app-skeleton__panel">
              <el-skeleton-item variant="h3" class="app-skeleton__title" />
              <div class="app-skeleton__chart-pair">
                <el-skeleton-item variant="circle" class="app-skeleton__chart-circle" />
                <div class="app-skeleton__list-body">
                  <el-skeleton-item v-for="row in 4" :key="row" variant="text" />
                </div>
              </div>
            </div>
            <div class="app-skeleton__panel">
              <el-skeleton-item variant="h3" class="app-skeleton__title" />
              <div class="app-skeleton__chart-pair">
                <el-skeleton-item variant="rect" class="app-skeleton__metric" />
                <div class="app-skeleton__list-body">
                  <el-skeleton-item v-for="row in 5" :key="row" variant="text" />
                </div>
              </div>
            </div>
          </div>
        </template>
        <el-skeleton-item v-else-if="variant === 'image'" variant="rect" class="app-skeleton__image" />
        <el-skeleton-item v-else-if="variant === 'inline'" variant="text" class="app-skeleton__inline-item" />
        <div v-else class="app-skeleton__text">
          <el-skeleton-item v-for="row in rows" :key="row" variant="text" />
        </div>
      </template>
    </el-skeleton>
  </div>
</template>

<style src="./app-skeleton.css"></style>
