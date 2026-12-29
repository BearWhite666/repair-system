<script setup lang="ts">
import { formatTime } from '@/api/progress'
import type { TicketReview } from '@/api/ticketReviews'

defineProps<{ review: TicketReview }>()
</script>

<template>
  <div class="space-y-1 text-body-sm">
    <p>
      <strong>{{ review.score }} / 5 星</strong>
      <time class="ml-2 text-ink-caption" :datetime="review.createdAt">{{ formatTime(review.createdAt) }}</time>
    </p>
    <p v-if="review.comment" class="whitespace-pre-wrap break-words text-ink-secondary">{{ review.comment }}</p>
  </div>
</template>
