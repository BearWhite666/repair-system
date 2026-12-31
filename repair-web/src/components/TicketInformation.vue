<script setup lang="ts">
import type { Detail, Order } from '@/api/progress'
import { formatTime } from '@/api/progress'
import { priorities } from '@/api/report'
import PrivateTicketImage from './PrivateTicketImage.vue'
defineProps<{ detail: Order & Partial<Detail>; worker?: boolean; contentOnly?: boolean }>()
</script>
<template>
  <div v-if="contentOnly" class="space-y-4">
    <p class="whitespace-pre-wrap break-words text-body">{{ detail.description || '暂无报修描述' }}</p>
    <div v-if="detail.photographs?.length" class="space-y-2">
      <h4 class="text-body-sm font-semibold text-ink-secondary">现场照片</h4>
      <div class="grid min-w-0 grid-cols-1 gap-2 sm:grid-cols-2">
        <PrivateTicketImage v-for="photo in detail.photographs" :key="photo.id" :photo="photo" />
      </div>
    </div>
  </div>
  <dl
    v-else
    class="grid grid-cols-[auto_minmax(0,1fr)] items-start gap-y-3 text-body-sm"
    :class="worker ? 'gap-x-4' : 'gap-x-5'"
  >
    <dt class="text-ink-caption">报修位置</dt>
    <dd class="break-words">{{ detail.building }} · {{ detail.room }}</dd>
    <template v-if="detail.categoryName"
      ><dt class="text-ink-caption">故障分类</dt>
      <dd>{{ detail.categoryName }}</dd></template
    >
    <template v-if="!worker"
      ><dt class="text-ink-caption">优先级</dt>
      <dd>{{ priorities[detail.priority] }}</dd></template
    >
    <template v-if="detail.description !== undefined"
      ><dt class="text-ink-caption">故障描述</dt>
      <dd class="whitespace-pre-wrap break-words">{{ detail.description || '暂无描述' }}</dd></template
    >
    <template v-if="worker && detail.reporterName"
      ><dt class="text-ink-caption">报修人</dt>
      <dd class="break-words">{{ detail.reporterName }}</dd></template
    >
    <template v-if="worker && detail.createdAt"
      ><dt class="text-ink-caption">报修时间</dt>
      <dd>
        <time :datetime="detail.createdAt">{{ formatTime(detail.createdAt) }}</time>
      </dd></template
    >
    <template v-if="detail.photographs !== undefined">
      <dt class="text-ink-caption">现场照片</dt>
      <dd v-if="detail.photographs.length" class="grid min-w-0 grid-cols-1 gap-2 sm:grid-cols-2">
        <PrivateTicketImage v-for="photo in detail.photographs" :key="photo.id" :photo="photo" />
      </dd>
      <dd v-else class="text-ink-caption">暂无现场照片</dd>
    </template>
  </dl>
</template>
