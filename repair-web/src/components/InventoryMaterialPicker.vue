<script setup lang="ts">
import AppSkeleton from '@/components/AppSkeleton.vue'
import { ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import cube from '@iconify-icons/ph/cube'
import {
  inventoryOptions,
  INVENTORY_MAX_MATERIALS,
  INVENTORY_MAX_QUANTITY,
  type InventoryOption,
  type InventoryUseDraft,
} from '@/api/inventory'

const props = defineProps<{ ticketId: string; modelValue: InventoryUseDraft[]; disabled: boolean }>()
const emit = defineEmits<{ 'update:modelValue': [InventoryUseDraft[]] }>()
const expanded = ref(false)
const query = ref('')
const applied = ref('')
const options = ref<InventoryOption[]>([])
const page = ref(1)
const count = ref(0)
const busy = ref(false)
const error = ref('')
const loaded = ref(false)
const size = 6
let sequence = 0

async function load(next = 1) {
  const seq = ++sequence
  const id = props.ticketId
  busy.value = true
  error.value = ''
  try {
    const result = await inventoryOptions(id, { q: applied.value, page: next, size })
    if (seq !== sequence || id !== props.ticketId) return
    options.value = result.items
    count.value = result.total
    page.value = next
    loaded.value = true
  } catch (cause) {
    if (seq !== sequence) return
    options.value = []
    count.value = 0
    loaded.value = false
    error.value = (cause as Error).message || '暂时无法查询备件，请重试。'
  } finally {
    if (seq === sequence) busy.value = false
  }
}

function toggle() {
  expanded.value = !expanded.value
  if (expanded.value && !loaded.value && !busy.value) void load()
}

function search() {
  applied.value = Array.from(query.value.trim()).slice(0, 100).join('')
  void load()
}

function add(option: InventoryOption) {
  if (
    props.disabled ||
    option.onHand < 1 ||
    props.modelValue.length >= INVENTORY_MAX_MATERIALS ||
    props.modelValue.some((line) => line.option.id === option.id)
  )
    return
  emit('update:modelValue', [...props.modelValue, { option, quantity: 1 }])
}

function change(itemId: string, quantity: number | undefined) {
  if (props.disabled) return
  emit(
    'update:modelValue',
    props.modelValue.map((line) => (line.option.id === itemId ? { ...line, quantity } : line)),
  )
}

function remove(itemId: string) {
  if (!props.disabled)
    emit(
      'update:modelValue',
      props.modelValue.filter((line) => line.option.id !== itemId),
    )
}

watch(
  () => props.ticketId,
  () => {
    ++sequence
    expanded.value = false
    query.value = ''
    applied.value = ''
    options.value = []
    count.value = 0
    page.value = 1
    loaded.value = false
    busy.value = false
    error.value = ''
  },
)
</script>

<template>
  <section class="space-y-3 rounded-control border border-line p-3">
    <button
      type="button"
      class="flex w-full items-center justify-between gap-2 rounded-control text-left text-body-sm focus-visible:shadow-focus"
      :aria-expanded="expanded"
      @click="toggle"
    >
      <span class="mobile-material-title"
        ><Icon :icon="cube" class="mobile-material-icon hidden" aria-hidden="true" /><strong>领用备件</strong>
        <span class="text-ink-caption">（选填）</span></span
      >
      <span class="flex shrink-0 items-center gap-2 text-caption text-ink-caption">
        <span v-if="modelValue.length">已选 {{ modelValue.length }} 项</span>
        <Icon :icon="expanded ? 'ph:caret-up' : 'ph:caret-down'" aria-hidden="true" />
      </span>
    </button>
    <div v-if="expanded" class="min-w-0 space-y-3 text-body-sm">
      <p class="text-caption text-ink-caption">只登记本次实际使用的备件。库存以确认完成时为准。</p>
      <ul v-if="modelValue.length" class="space-y-2" aria-label="已选备件">
        <li
          v-for="line in modelValue"
          :key="line.option.id"
          class="flex flex-wrap items-center justify-between gap-2 rounded-control border border-line p-2"
        >
          <div class="min-w-0 grow">
            <p class="break-words font-semibold">{{ line.option.name }}</p>
            <p class="break-words text-caption text-ink-caption">
              {{ [line.option.spec, line.option.unit].filter(Boolean).join(' · ') }}
            </p>
          </div>
          <div class="flex flex-wrap items-center gap-2">
            <el-input-number
              :model-value="line.quantity"
              :aria-label="`${line.option.name}领用数量`"
              :min="1"
              :max="INVENTORY_MAX_QUANTITY"
              :precision="0"
              :disabled="disabled"
              size="small"
              @update:model-value="change(line.option.id, $event)"
            />
            <el-button text :disabled="disabled" @click="remove(line.option.id)">移除</el-button>
          </div>
        </li>
      </ul>
      <form class="flex items-center gap-2" @submit.prevent="search">
        <el-input
          v-model="query"
          class="min-w-0"
          aria-label="搜索备件"
          placeholder="搜索备件名称或规格"
          maxlength="100"
          :disabled="disabled"
          clearable
          @clear="search"
        />
        <el-button native-type="submit" :disabled="disabled" :loading="busy">查询</el-button>
      </form>
      <AppSkeleton v-if="busy" variant="list" :rows="2" label="正在查询备件…" />
      <div v-else-if="error" class="flex flex-wrap items-center gap-2">
        <p role="alert" class="text-caption text-danger-fg">{{ error }}</p>
        <el-button text :disabled="disabled" @click="load()">重试查询</el-button>
      </div>
      <template v-else-if="loaded">
        <p v-if="!options.length" role="status" class="text-caption text-ink-caption">
          {{ applied ? '未找到匹配的备件' : '暂无可领用备件' }}
        </p>
        <ul v-else class="space-y-1" aria-label="库存查询结果">
          <li
            v-for="option in options"
            :key="option.id"
            class="flex min-w-0 items-center justify-between gap-2 border-b border-line py-2"
          >
            <div class="min-w-0">
              <p class="break-words">{{ [option.name, option.spec].filter(Boolean).join(' · ') }}</p>
              <p class="text-caption text-ink-caption">参考库存 {{ option.onHand }} {{ option.unit }}</p>
            </div>
            <el-button
              size="small"
              :disabled="
                disabled ||
                option.onHand === 0 ||
                modelValue.length >= INVENTORY_MAX_MATERIALS ||
                modelValue.some((line) => line.option.id === option.id)
              "
              @click="add(option)"
              >{{ modelValue.some((line) => line.option.id === option.id) ? '已选' : '选用' }}</el-button
            >
          </li>
        </ul>
        <el-pagination
          v-if="count > size"
          :current-page="page"
          :page-size="size"
          :total="count"
          :disabled="disabled"
          layout="prev, next"
          @current-change="load"
        />
      </template>
      <p v-if="modelValue.length >= INVENTORY_MAX_MATERIALS" class="text-caption text-ink-caption">
        单次最多选 20 项备件。
      </p>
    </div>
  </section>
</template>
