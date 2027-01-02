<script setup lang="ts">
import { computed, ref } from 'vue'
import { Icon } from '@iconify/vue'
import AdminDirectoryLayout from '@/components/AdminDirectoryLayout.vue'
import DirectorySelect from '@/components/DirectorySelect.vue'

const rows = [
  { id: 'RP-001', title: '教学楼走廊漏水', category: '水电', location: '教学楼 A 栋', status: '待处理' },
  { id: 'RP-002', title: '图书馆照明闪烁', category: '照明', location: '图书馆三楼', status: '维修中' },
  { id: 'RP-003', title: '宿舍门锁卡住', category: '门窗', location: '松园 B 栋', status: '待处理' },
  { id: 'RP-004', title: '实验楼网络中断', category: '网络', location: '实验楼', status: '已完成' },
]
const tabs = ['全部工单', '待处理', '维修中', '已完成']
const tab = ref(tabs[0])
const search = ref('')
const category = ref('')
const categoryOptions = [
  { value: '', label: '全部分类' },
  ...rows.map((row) => ({ value: row.category, label: row.category })),
]
const matched = computed(() =>
  rows.filter(
    (row) =>
      (tab.value === tabs[0] || tab.value === row.status) &&
      (!category.value || row.category === category.value) &&
      (!search.value.trim() || [row.title, row.id].some((value) => value.includes(search.value.trim()))),
  ),
)
const selected = ref<string[]>([])
const page = ref(1)
const size = ref(10)
const pageSizes = [10, 20, 50].map((value) => ({ value, label: value + ' 条 / 页' }))
function chooseTab(value: string) {
  tab.value = value
  resetSelection()
}
function resetSelection() {
  selected.value = []
  page.value = 1
}
</script>

<template>
  <AdminDirectoryLayout
    title="工单管理"
    count-label="条工单"
    selection-unit="条"
    :total="matched.length"
    :selected="selected.length"
    :page="page"
    :page-size="size"
    :page-sizes="pageSizes"
    @clear-selection="selected = []"
    @update:page-size="size = $event"
    @page-size-change="resetSelection"
    @page-change="page = $event"
  >
    <template #actions><span class="text-body-sm text-ink-caption">开发预览 · 示例工单</span></template>
    <template #segments>
      <div v-sliding-selection class="segments" role="group" aria-label="工单状态">
        <button
          v-for="label in tabs"
          :key="label"
          type="button"
          :aria-pressed="tab === label"
          @click="chooseTab(label)"
        >
          {{ label }}
        </button>
      </div>
    </template>
    <template #selection>
      <button type="button" disabled>批量操作（占位）</button>
    </template>
    <template #filters>
      <div class="tools">
        <el-input
          v-model="search"
          aria-label="搜索工单"
          placeholder="搜索工单号或标题"
          clearable
          @input="resetSelection"
        >
          <template #prefix><Icon icon="ph:magnifying-glass" aria-hidden="true" /></template>
        </el-input>
        <DirectorySelect v-model="category" label="故障分类" :options="categoryOptions" @change="resetSelection" />
      </div>
    </template>
    <template #table>
      <table aria-label="示例工单">
        <thead>
          <tr>
            <th scope="col" class="preview-select">
              <el-checkbox
                aria-label="全选本页"
                :disabled="!matched.length"
                :model-value="matched.length > 0 && selected.length === matched.length"
                :indeterminate="selected.length > 0 && selected.length < matched.length"
                @change="(value: boolean | string | number) => (selected = value ? matched.map((row) => row.id) : [])"
              />
            </th>
            <th scope="col">工单</th>
            <th scope="col" class="preview-desktop">故障分类</th>
            <th scope="col" class="preview-desktop">位置</th>
            <th scope="col">状态</th>
            <th scope="col" class="text-right preview-desktop">操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in matched" :key="row.id" :class="{ 'bg-row-selected': selected.includes(row.id) }">
            <td class="preview-select">
              <input v-model="selected" type="checkbox" :value="row.id" :aria-label="'选择' + row.title" />
            </td>
            <td>
              <strong class="font-semibold">{{ row.title }}</strong><small>{{ row.id }}</small>
            </td>
            <td class="preview-desktop">{{ row.category }}</td>
            <td class="preview-desktop">{{ row.location }}</td>
            <td>
              <el-tag
                round
                :type="row.status === '已完成' ? 'success' : row.status === '待处理' ? 'warning' : 'primary'"
                >{{ row.status }}</el-tag
              >
            </td>
            <td class="preview-desktop">
              <div class="row-tools"><button type="button" disabled>查看</button></div>
            </td>
          </tr>
        </tbody>
      </table>
      <p v-if="!matched.length" class="p-5 text-center text-ink-caption">没有匹配的示例工单</p>
    </template>
  </AdminDirectoryLayout>
</template>

<style scoped src="./directory.css"></style>
<style scoped src="./admin-segments.css"></style>
<style scoped>
.preview-select {
  width: 42px;
  text-align: center;
  padding-left: var(--bx-space-4);
}
@media (width < 768px) {
  .preview-desktop {
    display: none;
  }
  .preview-select {
    width: var(--bx-space-8);
    padding-inline: var(--bx-space-1);
  }
  .segments button {
    min-height: var(--bx-size-touch);
    padding-inline: var(--bx-space-2);
    white-space: nowrap;
  }
}
</style>
