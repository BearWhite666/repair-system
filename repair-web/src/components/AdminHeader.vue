<script setup lang="ts">
import { computed, ref } from 'vue'
import { Icon } from '@iconify/vue'
import AdminDialogHeading from '@/components/AdminDialogHeading.vue'
import ThemeToggle from '@/components/ThemeToggle.vue'
import NotificationCenter from '@/components/NotificationCenter.vue'
import logo from '@/assets/brand-logo.svg'

const props = defineProps<{
  mobile: boolean
  expanded: boolean
  drawerOpen: boolean
  breadcrumb?: string
  category: boolean
  formalEmergency?: boolean
  workspace?: 'admin' | 'worker'
  workerMobileTabs?: boolean
  personal?: boolean
}>()
const emit = defineEmits<{ toggle: [] }>()
const worker = computed(() => props.workspace === 'worker')
const helpTitle = computed(() => (worker.value ? '维修工工作区帮助' : props.category ? '故障分类帮助' : '用户管理帮助'))
const help = ref(false)
</script>
<template>
  <header
    class="sticky top-0 z-sticky flex h-header items-center justify-between gap-2 bg-surface-header px-2 sm:px-4 md:px-page"
  >
    <RouterLink
      v-if="workerMobileTabs"
      to="/worker/tasks"
      class="ml-2 flex min-w-0 items-center gap-2.5 text-title font-bold"
    >
      <img :src="logo" data-brand-logo class="h-8 w-8" alt="" />校园报修
    </RouterLink>
    <div v-else class="flex min-w-0 items-center gap-2 max-[359px]:gap-1">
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
      <span class="shrink-0 text-body-sm text-ink-secondary">{{
        personal ? '个人中心' : worker ? '工作空间' : '系统管理'
      }}</span>
      <Icon icon="ph:caret-right" class="hidden shrink-0 text-ink-caption sm:block" aria-hidden="true" />
      <span class="hidden truncate text-body-sm text-ink-caption sm:inline">{{ breadcrumb }}</span>
    </div>
    <div class="flex items-center gap-2 max-[359px]:gap-1">
      <ThemeToggle />
      <NotificationCenter :role="worker ? 'worker' : 'admin'" :legacy-hazards="!worker && formalEmergency" />
      <button
        v-if="!workerMobileTabs"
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
    <div v-if="worker" class="grid gap-4 leading-relaxed">
      <p>我的任务中查看分配给你的工单，按实际维修进度完成维修。</p>
      <p>在岗状态决定是否接收新的派单；离岗不影响已有任务。具备值班资格时可在险情值班中查看当前责任事件。</p>
    </div>
    <p v-else-if="category">点击「新增分类」添加故障分类。可编辑分类名称、排序和说明。停用分类后仍保留历史记录。</p>
    <div v-else class="grid gap-4 leading-relaxed">
      <p>按姓名、用户名或学工号搜索，可以同时筛选组织、身份和账号状态。</p>
      <p>勾选本页用户后，可调整当前部门、分配角色、导出名单或启停账号。调整部门不会更改已发放的编号。</p>
      <p>重置密码后旧会话失效，用户下次登录须修改密码。禁用账号会阻止登录。</p>
      <p>批量导入请使用 CSV 模板，修正后只重传失败行。</p>
    </div>
    <template #footer><el-button @click="help = false">关闭</el-button></template>
  </el-dialog>
</template>
