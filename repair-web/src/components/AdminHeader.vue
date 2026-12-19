<script setup lang="ts">
import { computed, ref } from 'vue'
import { Icon } from '@iconify/vue'
import AdminDialogHeading from '@/components/AdminDialogHeading.vue'
import { importJobs, type Job } from '@/api/users'
import ThemeToggle from '@/components/ThemeToggle.vue'

const props = defineProps<{
  mobile: boolean
  expanded: boolean
  drawerOpen: boolean
  breadcrumb?: string
  category: boolean
}>()
const emit = defineEmits<{ toggle: [] }>()
const helpTitle = computed(() => (props.category ? '故障分类帮助' : '用户管理帮助'))
const help = ref(false)
const notices = ref(false)
const recent = ref<Job[]>([])
const note = ref('')
async function showNotices() {
  notices.value = true
  note.value = '正在加载…'
  try {
    recent.value = (await importJobs(1)).items
    note.value = recent.value.length ? '' : '暂无导入通知'
  } catch {
    note.value = '暂时无法加载导入通知'
  }
}
</script>
<template>
  <header
    class="sticky top-0 z-sticky flex h-header items-center justify-between gap-2 bg-surface-header px-2 sm:px-4 md:px-page"
  >
    <div class="flex min-w-0 items-center gap-2">
      <el-button
        class="!h-touch !w-touch md:!h-tool md:!w-tool shrink-0"
        text
        :aria-label="mobile ? '打开导航' : expanded ? '折叠侧栏' : '展开侧栏'"
        :aria-expanded="mobile ? drawerOpen : expanded"
        :aria-controls="mobile ? 'admin-mobile-nav' : 'admin-sidebar'"
        @click="emit('toggle')"
      >
        <Icon :icon="mobile ? 'ph:list' : 'ph:sidebar-simple'" class="h-5 w-5" aria-hidden="true" />
      </el-button>
      <span class="shrink-0 text-body-sm text-ink-secondary">系统管理</span>
      <Icon icon="ph:caret-right" class="hidden shrink-0 text-ink-caption sm:block" aria-hidden="true" />
      <span class="hidden truncate text-body-sm text-ink-caption sm:inline">{{ breadcrumb }}</span>
    </div>
    <div class="flex items-center gap-2">
      <ThemeToggle />
      <button
        class="grid h-touch w-touch place-items-center rounded-full text-ink-secondary hover:bg-surface-sunken md:h-tool md:w-tool"
        aria-label="通知"
        @click="showNotices"
      >
        <Icon icon="ph:bell" width="22" />
      </button>
      <button
        class="grid h-touch w-touch place-items-center rounded-full text-ink-secondary hover:bg-surface-sunken md:h-tool md:w-tool"
        aria-label="帮助"
        @click="help = true"
      >
        <Icon icon="ph:question" width="22" />
      </button>
    </div>
  </header>
  <el-dialog v-model="help" :title="helpTitle" class="reference-dialog" align-center>
    <template #header="{ titleId }"
      ><AdminDialogHeading :id="titleId" :title="helpTitle" subtitle="使用指南" icon="ph:question"
    /></template>
    <p v-if="category">点击「新增分类」添加故障分类。可编辑分类名称、排序和说明。停用分类后仍保留历史记录。</p>
    <div v-else class="grid gap-4 leading-relaxed">
      <p>按姓名、用户名或学工号搜索，可以同时筛选组织、身份和账号状态。</p>
      <p>勾选本页用户后，可调整当前部门、分配角色、导出名单或启停账号。调整部门不会更改已发放的编号。</p>
      <p>重置密码后旧会话失效，用户下次登录须修改密码。禁用账号会阻止登录。</p>
      <p>批量导入请使用 CSV 模板，修正后只重传失败行。</p>
    </div>
    <template #footer><el-button @click="help = false">关闭</el-button></template>
  </el-dialog>
  <el-dialog v-model="notices" title="通知" class="reference-dialog" align-center>
    <template #header="{ titleId }"
      ><AdminDialogHeading :id="titleId" title="通知" subtitle="最近的导入任务" icon="ph:bell"
    /></template>
    <p v-if="note">{{ note }}</p>
    <div v-else class="max-h-64 overflow-auto">
      <p v-for="job in recent" :key="job.id" class="border-b border-line-divider py-3">
        任务 {{ job.id.slice(0, 8) }} ·
        {{ job.status === 'INTERRUPTED' ? '已中断' : job.status === 'COMPLETE' ? '已完成' : '处理中' }} · 成功
        {{ job.success }} 人，失败 {{ job.failed }} 人
      </p>
    </div>
    <template #footer
      ><RouterLink class="text-link" to="/admin/users/import" @click="notices = false"
        >查看导入记录</RouterLink
      ></template
    ></el-dialog
  >
</template>
