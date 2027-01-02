<script setup lang="ts">
import { Icon } from '@iconify/vue'
import chatIcon from '@iconify-icons/ph/chat-circle-text'
import caretRight from '@iconify-icons/ph/caret-right'
defineProps<{ label: string; person?: string; unread: number }>()
const emit = defineEmits<{ open: [] }>()
</script>
<template>
  <button
    type="button"
    class="mobile-contact-entry flex w-full min-w-0 items-center gap-3 rounded-control border border-line bg-surface p-3 text-left hover:bg-row-hover"
    :aria-label="label + (person ? ' ' + person : '') + (unread ? '，' + unread + '条未读消息' : '')"
    @click="emit('open')"
  >
    <span class="mobile-contact-identity hidden" aria-hidden="true">
      <span class="mobile-contact-avatar">{{ person?.slice(0, 1) || '人' }}</span>
      <strong>{{ person || (label.includes('维修工') ? '维修工' : '报修人') }}</strong>
    </span>
    <span class="mobile-contact-cta hidden" aria-hidden="true">
      <Icon :icon="chatIcon" />{{ label
      }}<span v-if="unread" class="rounded-full bg-danger px-1 text-caption text-white">{{
        unread > 99 ? '99+' : unread
      }}</span>
    </span>
    <Icon :icon="chatIcon" class="mobile-contact-desktop size-6 shrink-0 text-link" aria-hidden="true" />
    <span class="mobile-contact-desktop min-w-0 flex-1"
      ><span class="flex flex-wrap items-center gap-2 font-semibold"
        >{{ label
        }}<span
          v-if="unread"
          class="rounded-full bg-danger px-2 text-caption text-white"
          :aria-label="unread + '条未读消息'"
          >{{ unread > 99 ? '99+' : unread }}</span
        ></span
      ><span v-if="person" class="block break-words text-body-sm text-ink-secondary">{{ person }}</span></span
    >
    <Icon :icon="caretRight" class="mobile-contact-desktop size-4 shrink-0 text-ink-caption" aria-hidden="true" />
  </button>
</template>
