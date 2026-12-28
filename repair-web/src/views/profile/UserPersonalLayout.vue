<script setup lang="ts">
import { Icon } from '@iconify/vue'
import { useRoute } from 'vue-router'
import { personalLinks } from '@/router/profileRoutes'
import { useProfileStore } from '@/stores/profile'

const route = useRoute()
const profile = useProfileStore()
const links = personalLinks('user')
</script>

<template>
  <div :role="route.name === 'user-history' ? undefined : 'main'" class="mx-auto w-[92%] max-w-[1080px] py-5 md:py-7">
    <h1 v-if="profile.supported" class="mb-5 hidden text-display font-semibold min-[821px]:block">个人中心</h1>
    <div
      class="grid min-w-0 items-start gap-5"
      :class="profile.supported ? 'min-[821px]:grid-cols-[minmax(9rem,0.23fr)_minmax(0,1fr)]' : ''"
    >
      <nav v-if="profile.supported" class="hidden min-w-0 space-y-1 min-[821px]:block" aria-label="个人中心导航">
        <template v-for="link in links" :key="link.name">
          <p v-if="link.name === 'user-profile'" class="px-3 py-2 text-body-sm text-ink-caption">个人设置</p>
          <p
            v-if="link.name === 'user-history'"
            class="mt-4 border-t border-line px-3 pt-3 text-body-sm text-ink-caption"
          >
            工单记录
          </p>
          <RouterLink
            :to="{ name: link.name }"
            class="flex min-h-touch items-center gap-3 rounded-control px-3 text-body focus-visible:shadow-focus"
            :class="
              route.name === link.name || (link.name === 'user-profile' && route.name === 'user-me')
                ? 'bg-primary-subtle font-semibold text-link'
                : 'text-ink-secondary hover:bg-primary-subtle hover:text-link'
            "
          >
            <Icon :icon="link.icon" class="h-5 w-5 shrink-0" aria-hidden="true" />{{ link.label }}
          </RouterLink>
        </template>
      </nav>
      <div class="min-w-0"><RouterView /></div>
    </div>
  </div>
</template>
