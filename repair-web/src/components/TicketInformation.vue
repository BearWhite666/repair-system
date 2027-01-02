<script setup lang="ts">
import { Icon } from '@iconify/vue'
import mapPin from '@iconify-icons/ph/map-pin'
import type { Detail, Order } from '@/api/progress'
import { formatTime } from '@/api/progress'
import { priorities } from '@/api/report'
import PrivateTicketImage from './PrivateTicketImage.vue'
defineProps<{
  detail: Order & Partial<Detail>
  worker?: boolean
  contentOnly?: boolean
  compact?: boolean
  contactShown?: boolean
}>()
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
  <div v-else-if="compact" class="mobile-ticket-information-compact">
    <p class="mobile-detail-location">
      <Icon :icon="mapPin" aria-hidden="true" /><span class="sr-only">报修位置：</span>{{ detail.building }} ·
      {{ detail.room }}
    </p>
    <p v-if="detail.createdAt" class="mobile-detail-time">
      <Icon icon="ph:clock" aria-hidden="true" /><span class="sr-only">报修时间：</span
      ><time :datetime="detail.createdAt">{{ formatTime(detail.createdAt) }}</time>
    </p>
    <div class="mobile-detail-metadata">
      <span v-if="detail.categoryName"><span class="sr-only">故障分类：</span>{{ detail.categoryName }}</span>
      <span v-if="!worker"><span class="sr-only">优先级：</span>{{ priorities[detail.priority] }}</span>
      <span v-if="worker && detail.reporterName && !contactShown">报修人：{{ detail.reporterName }}</span>
    </div>
    <p v-if="detail.description !== undefined" class="mobile-detail-description">
      <span class="sr-only">故障描述：</span>{{ detail.description || '暂无描述' }}
    </p>
    <div v-if="detail.photographs?.length" class="mobile-ticket-photo-grid" aria-label="现场照片">
      <PrivateTicketImage v-for="photo in detail.photographs" :key="photo.id" :photo="photo" />
    </div>
    <p v-else-if="detail.photographs !== undefined" class="mobile-detail-no-photo">暂无现场照片</p>
  </div>
  <dl
    v-else
    class="grid grid-cols-[auto_minmax(0,1fr)] items-start gap-y-3 text-body-sm"
    :class="worker ? 'gap-x-4' : 'gap-x-5'"
  >
    <dt class="ticket-info-location-label text-ink-caption">报修位置</dt>
    <dd class="ticket-info-location break-words">{{ detail.building }} · {{ detail.room }}</dd>
    <template v-if="detail.categoryName"
      ><dt class="ticket-info-category text-ink-caption">故障分类</dt>
      <dd class="ticket-info-category">{{ detail.categoryName }}</dd></template
    >
    <template v-if="!worker"
      ><dt class="text-ink-caption">优先级</dt>
      <dd>{{ priorities[detail.priority] }}</dd></template
    >
    <template v-if="detail.description !== undefined"
      ><dt class="ticket-info-description-label text-ink-caption">故障描述</dt>
      <dd class="ticket-info-description whitespace-pre-wrap break-words">
        {{ detail.description || '暂无描述' }}
      </dd></template
    >
    <template v-if="worker && detail.reporterName"
      ><dt class="ticket-info-reporter text-ink-caption">报修人</dt>
      <dd class="ticket-info-reporter break-words">{{ detail.reporterName }}</dd></template
    >
    <template v-if="worker && detail.createdAt"
      ><dt class="ticket-info-time-label text-ink-caption">报修时间</dt>
      <dd class="ticket-info-time">
        <time :datetime="detail.createdAt">{{ formatTime(detail.createdAt) }}</time>
      </dd></template
    >
    <template v-if="detail.photographs !== undefined">
      <dt class="ticket-info-photo-label text-ink-caption">现场照片</dt>
      <dd v-if="detail.photographs.length" class="ticket-info-photos grid min-w-0 grid-cols-1 gap-2 sm:grid-cols-2">
        <PrivateTicketImage v-for="photo in detail.photographs" :key="photo.id" :photo="photo" />
      </dd>
      <dd v-else class="ticket-info-photos-empty text-ink-caption">暂无现场照片</dd>
    </template>
  </dl>
</template>
