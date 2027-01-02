<script setup lang="ts">
import AppSkeleton from '@/components/AppSkeleton.vue'
import { onMounted, onUnmounted, ref, watch } from 'vue'
import { privateImage, type TicketPhoto } from '@/api/chat'
import { useAuthStore } from '@/stores/auth'
const props = defineProps<{ photo: TicketPhoto }>()
const auth = useAuthStore()
const src = ref('')
const root = ref<HTMLElement>()
const visible = ref(false)
let observer: IntersectionObserver | undefined
onMounted(() => {
  if (typeof IntersectionObserver === 'undefined' || !root.value) visible.value = true
  else {
    observer = new IntersectionObserver(
      (entries) => {
        if (entries.some((x) => x.isIntersecting)) {
          visible.value = true
          observer?.disconnect()
        }
      },
      { rootMargin: '120px' },
    )
    observer.observe(root.value)
  }
})
onUnmounted(() => observer?.disconnect())
const error = ref(false)
const opened = ref(false)
watch(
  [() => props.photo.id, () => auth.token, visible],
  async ([id, , shouldLoad], _, cleanup) => {
    let current = true
    let url = ''
    cleanup(() => {
      current = false
      if (url) URL.revokeObjectURL(url)
      src.value = ''
      opened.value = false
    })
    error.value = false
    if (!shouldLoad) return
    try {
      const blob = await privateImage(id)
      if (!current) return
      if (!/^image\/(jpeg|png|webp)$/.test(blob.type)) throw new Error('无效图片')
      url = URL.createObjectURL(blob)
      src.value = url
    } catch {
      if (current) error.value = true
    }
  },
  { immediate: true },
)
</script>
<template>
  <div ref="root" class="min-w-0 max-w-full">
    <button
      v-if="src"
      type="button"
      class="block max-w-full rounded-control border border-line overflow-hidden"
      :aria-label="'预览图片 ' + photo.name"
      @click="opened = true"
    >
      <img :src="src" :alt="photo.name" class="block h-28 w-40 max-w-full object-cover" />
    </button>
    <p v-else-if="error" class="text-body-sm text-ink-caption" role="status">图片暂不可查看</p>
    <AppSkeleton v-else variant="image" class="h-28 !w-40 max-w-full" label="正在读取图片…" />
    <el-dialog v-if="src" v-model="opened" :title="photo.name" width="min(720px,92vw)">
      <img :src="src" :alt="photo.name" class="mx-auto max-h-[70vh] max-w-full object-contain" />
    </el-dialog>
  </div>
</template>
