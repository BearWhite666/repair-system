<script setup lang="ts">
import { computed } from 'vue'
import { formatTime } from '@/api/progress'
import type { TicketReview } from '@/api/ticketReviews'

const props = defineProps<{ review: TicketReview; confirmationTime?: string | null }>()
const duplicateConfirmationMinute = computed(
  () =>
    Boolean(props.confirmationTime) &&
    Math.floor(Date.parse(props.confirmationTime ?? '') / 60000) ===
      Math.floor(Date.parse(props.review.createdAt) / 60000),
)
</script>

<template>
  <div class="space-y-1 text-body-sm">
    <div class="flex flex-wrap items-center gap-x-2">
      <span role="img" :aria-label="'评分 ' + review.score + ' / 5 星'">
        <el-rate :model-value="review.score" disabled aria-hidden="true" />
      </span>
      <time v-if="!duplicateConfirmationMinute" class="text-ink-caption" :datetime="review.createdAt">
        <span v-if="confirmationTime !== undefined">评价时间 </span>{{ formatTime(review.createdAt) }}
      </time>
    </div>
    <p v-if="review.comment" class="whitespace-pre-wrap break-words text-ink-secondary">{{ review.comment }}</p>
  </div>
</template>
