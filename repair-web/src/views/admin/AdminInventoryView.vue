<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import AdminDirectoryLayout from '@/components/AdminDirectoryLayout.vue'
import AdminDialogHeading from '@/components/AdminDialogHeading.vue'
import AdminEmptyState from '@/components/AdminEmptyState.vue'
import { formatTime } from '@/api/progress'
import type { ApiError } from '@/api/http'
import {
  createInventoryItem,
  inventoryItems,
  inventoryMovements,
  inventoryQuantity,
  INVENTORY_MAX_QUANTITY,
  recordInventoryMovement,
  updateInventoryItem,
  type InventoryItem,
  type InventoryMovement,
  type InventoryMovementCommand,
  type ManualMovementType,
} from '@/api/inventory'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const query = ref('')
const appliedQuery = ref('')
const filter = ref<'all' | 'enabled' | 'disabled' | 'low'>('all')
const rows = ref<InventoryItem[]>([])
const page = ref(1)
const size = ref(20)
const total = ref(0)
const loading = ref(false)
const listError = ref('')
const message = ref('')
const pageSizes = [10, 20, 50].map((value) => ({ value, label: value + ' 条/页' }))
let request = 0

async function load(next = page.value) {
  const seq = ++request
  loading.value = true
  listError.value = ''
  try {
    const result = await inventoryItems({
      q: appliedQuery.value,
      enabled: filter.value === 'enabled' ? true : filter.value === 'disabled' ? false : undefined,
      lowOnly: filter.value === 'low',
      page: next,
      size: size.value,
    })
    if (seq !== request) return
    const last = Math.max(1, Math.ceil(result.total / size.value))
    if (result.items.length === 0 && next > last) {
      void load(last)
      return
    }
    page.value = next
    rows.value = result.items
    total.value = result.total
  } catch (cause) {
    if (seq !== request) return
    rows.value = []
    total.value = 0
    listError.value = (cause as Error).message || '暂时无法读取库存。'
  } finally {
    if (seq === request) loading.value = false
  }
}

function search() {
  appliedQuery.value = query.value.trim()
  void load(1)
}

const editOpen = ref(false)
const editItem = ref<InventoryItem>()
const saving = ref(false)
const formError = ref('')
const catalogForm = reactive({
  skuCode: '',
  name: '',
  spec: '',
  unit: '',
  lowThreshold: 0 as number | undefined,
  enabled: true,
})

function openCatalog(item?: InventoryItem) {
  editItem.value = item
  Object.assign(catalogForm, {
    skuCode: item?.skuCode ?? '',
    name: item?.name ?? '',
    spec: item?.spec ?? '',
    unit: item?.unit ?? '',
    lowThreshold: item?.lowThreshold ?? 0,
    enabled: item?.enabled ?? true,
  })
  formError.value = ''
  editOpen.value = true
}

async function saveCatalog() {
  if (saving.value || pending.value) return
  const sku = catalogForm.skuCode.trim().toUpperCase()
  const name = catalogForm.name.trim()
  const spec = catalogForm.spec.trim()
  const unit = catalogForm.unit.trim()
  const threshold = catalogForm.lowThreshold
  if (
    !name ||
    !unit ||
    !inventoryQuantity(threshold, 0) ||
    (!editItem.value && !/^[A-Z0-9][A-Z0-9._-]{0,63}$/.test(sku))
  ) {
    formError.value = '请输入物品名称、单位、有效编码和非负整数阈值。'
    return
  }
  saving.value = true
  formError.value = ''
  try {
    const target = editItem.value
    const result = target
      ? await updateInventoryItem(target.id, {
          metadataVersion: target.metadataVersion,
          name,
          spec,
          lowThreshold: threshold,
          enabled: catalogForm.enabled,
        })
      : await createInventoryItem({ skuCode: sku, name, spec, unit, lowThreshold: threshold })
    if (selected.value?.id === result.id) selected.value = result
    message.value = target ? '规格已更新。' : '规格已新建，初始库存为 0，可登记入库。'
    editOpen.value = false
    void load()
  } catch (cause) {
    formError.value = (cause as Error).message || '无法保存，请稍后重试。'
  } finally {
    saving.value = false
  }
}

const movementNames = {
  RECEIPT: '入库',
  MANUAL_OUT: '手工出库',
  ADJUST_IN: '盘盈补入',
  ADJUST_OUT: '盘亏扣减',
  RETURN: '实物退料',
  COMPLETION_USE: '工单领用',
} as const
const movementChoices = ['RECEIPT', 'MANUAL_OUT', 'ADJUST_IN', 'ADJUST_OUT'] as const
const journalOpen = ref(false)
const selected = ref<InventoryItem>()
const journal = ref<InventoryMovement[]>([])
const journalPage = ref(1)
const journalTotal = ref(0)
const journalSize = 10
const journalBusy = ref(false)
const journalError = ref('')
let journalRequest = 0

async function readJournal(next = journalPage.value) {
  const item = selected.value
  if (!item) return
  const seq = ++journalRequest
  journalError.value = ''
  journalBusy.value = true
  try {
    const result = await inventoryMovements({ itemId: item.id, page: next, size: journalSize })
    if (seq !== journalRequest || selected.value?.id !== item.id) return
    journal.value = result.items
    journalTotal.value = result.total
    journalPage.value = next
  } catch (cause) {
    if (seq !== journalRequest) return
    journal.value = []
    journalTotal.value = 0
    journalError.value = (cause as Error).message || '暂时无法读取库存流水。'
  } finally {
    if (seq === journalRequest) journalBusy.value = false
  }
}

function openJournal(item: InventoryItem) {
  selected.value = item
  journal.value = []
  journalTotal.value = 0
  journalPage.value = 1
  journalOpen.value = true
  void readJournal(1)
}

const movementOpen = ref(false)
const movementItem = ref<InventoryItem>()
const origin = ref<InventoryMovement>()
const moving = ref(false)
const movementError = ref('')
const movementForm = reactive({ type: 'RECEIPT' as ManualMovementType, quantity: 1 as number | undefined, reason: '' })
const pending = ref<InventoryMovementCommand>()
const retryingPending = computed(() => pending.value !== undefined)
const reasonRequired = computed(() => movementForm.type === 'RETURN' || movementForm.type.startsWith('ADJUST_'))
const storageKey = computed(() => (auth.user ? 'bx_inventory_pending:' + auth.user.id : undefined))

function readPending() {
  const key = storageKey.value
  if (!key) return undefined
  try {
    const raw = JSON.parse(sessionStorage.getItem(key) ?? 'null') as Partial<InventoryMovementCommand> | null
    if (
      raw &&
      typeof raw.commandId === 'string' &&
      /^[A-Za-z0-9_-]{8,64}$/.test(raw.commandId) &&
      typeof raw.itemId === 'string' &&
      /^[1-9]\d*$/.test(raw.itemId) &&
      inventoryQuantity(raw.quantity) &&
      (raw.type === 'RETURN' || movementChoices.some((type) => type === raw.type)) &&
      (raw.reason === undefined || (typeof raw.reason === 'string' && raw.reason.length <= 600)) &&
      (raw.type !== 'RETURN' ||
        (typeof raw.originalMovementId === 'string' && /^[1-9]\d*$/.test(raw.originalMovementId)))
    ) {
      return raw as InventoryMovementCommand
    }
  } catch {
    // 浏览器禁用会话存储时，本页面仍保留原请求，且可原样重试。
  }
  return undefined
}

function remember(command: InventoryMovementCommand | undefined, key = storageKey.value) {
  if (key === storageKey.value) pending.value = command
  if (!key) return
  try {
    if (command) sessionStorage.setItem(key, JSON.stringify(command))
    else sessionStorage.removeItem(key)
  } catch {
    // 不把浏览器存储失败误报为库存写失败。
  }
}

function openMovement(item: InventoryItem, original?: InventoryMovement) {
  if (!item.enabled || pending.value) return
  movementItem.value = item
  origin.value = original
  Object.assign(movementForm, { type: original ? 'RETURN' : 'RECEIPT', quantity: 1, reason: '' })
  movementError.value = ''
  movementOpen.value = true
}

function canReturn(row: InventoryMovement) {
  return row.type === 'COMPLETION_USE' || row.type === 'MANUAL_OUT'
}

function newCommandId() {
  return Array.from(crypto.getRandomValues(new Uint8Array(16)), (byte) => byte.toString(16).padStart(2, '0')).join('')
}

function openPending() {
  if (!pending.value) return
  movementItem.value = undefined
  origin.value = undefined
  Object.assign(movementForm, {
    type: pending.value.type,
    quantity: pending.value.quantity,
    reason: pending.value.reason ?? '',
  })
  movementError.value = ''
  movementOpen.value = true
}

async function saveMovement() {
  if (moving.value) return
  let command = pending.value
  const wasUncertain = command !== undefined
  if (!command) {
    const item = movementItem.value
    const quantity = movementForm.quantity
    const reason = movementForm.reason.trim()
    if (!item || !inventoryQuantity(quantity) || (reasonRequired.value && !reason)) {
      movementError.value = '请输入正整数数量，并填写需要的操作原因。'
      return
    }
    if (origin.value && quantity > origin.value.quantity) {
      movementError.value = '退回数量不能超过原出库数量。'
      return
    }
    try {
      command = {
        commandId: newCommandId(),
        itemId: item.id,
        type: movementForm.type,
        quantity,
        reason,
        ...(origin.value ? { originalMovementId: origin.value.id } : {}),
      }
    } catch {
      movementError.value = '无法生成操作编号，请刷新页面后重试。'
      return
    }
  }
  const key = storageKey.value
  remember(command, key)
  moving.value = true
  movementError.value = ''
  try {
    const receipt = await recordInventoryMovement(command)
    remember(undefined, key)
    if (key !== storageKey.value) return
    message.value = movementNames[receipt.type] + '已登记，可在对应规格的流水中查看。'
    movementOpen.value = false
    void load()
    if (journalOpen.value && selected.value?.id === receipt.itemId) void readJournal(1)
  } catch (cause) {
    if (key !== storageKey.value) return
    const failure = cause as ApiError
    // 只在服务明确表示当前命令未提交时解除保护；代理断线或服务器错误都可能发生在提交后。
    const rejected = [40001, 40401, 40901].includes(failure.code ?? 0) && failure.reason !== 'INVENTORY_COMMAND_CHANGED'
    const notAuthorized = [40101, 40301, 40302].includes(failure.code ?? 0)
    if (rejected || (!wasUncertain && notAuthorized)) {
      remember(undefined, key)
      movementError.value = failure.message || '本次未登记，请核对后重试。'
      if (!movementItem.value) {
        message.value = movementError.value
        movementOpen.value = false
      }
    } else {
      movementError.value = notAuthorized
        ? '尚无法核对原操作。请恢复库存权限后用原请求重试。'
        : '暂时无法确认结果。请使用原请求重试，避免重复记账。'
    }
  } finally {
    moving.value = false
  }
}

watch(storageKey, () => {
  pending.value = readPending()
  movementOpen.value = false
})
onMounted(() => {
  pending.value = readPending()
  void load()
})
</script>

<template>
  <AdminDirectoryLayout
    title="库存管理"
    count-label="项备件"
    selection-unit="项"
    :total="total"
    :selected="0"
    :page="page"
    :page-size="size"
    :page-sizes="pageSizes"
    :table-visible="rows.length > 0 || (!loading && !listError)"
    @update:page-size="size = $event"
    @page-size-change="load(1)"
    @page-change="load"
  >
    <template #actions>
      <el-button type="primary" :disabled="retryingPending" @click="openCatalog()">
        <Icon icon="ph:plus" aria-hidden="true" />新建备件规格
      </el-button>
    </template>
    <template #notices>
      <div
        v-if="pending && !movementOpen"
        class="mb-3 flex flex-wrap items-center gap-2 rounded-control border border-line p-3"
      >
        <p role="status" class="text-body-sm">有一笔库存操作尚未确认，请先核对该笔记账结果。</p>
        <el-button @click="openPending">继续确认</el-button>
      </div>
      <p v-if="message" role="status" class="mb-3 text-body-sm text-ink-secondary">{{ message }}</p>
    </template>
    <template #filters>
      <form class="mb-3 flex flex-wrap items-center gap-2" @submit.prevent="search">
        <el-input
          v-model="query"
          class="w-full sm:max-w-72"
          aria-label="搜索库存备件"
          placeholder="搜索名称、规格或编码"
          maxlength="100"
          clearable
          @clear="search"
        />
        <el-select v-model="filter" class="max-w-36" aria-label="库存状态" @change="load(1)">
          <el-option value="all" label="全部库存" />
          <el-option value="low" label="低库存" />
          <el-option value="enabled" label="已启用" />
          <el-option value="disabled" label="已停用" />
        </el-select>
        <el-button native-type="submit" :loading="loading">
          <Icon icon="ph:magnifying-glass" aria-hidden="true" />查询
        </el-button>
        <span v-if="filter === 'low'" class="text-caption text-ink-caption">只显示当前库存低于阈值的启用备件。</span>
      </form>
    </template>
    <template #table-status>
      <div v-if="listError" class="flex flex-wrap items-center gap-2 py-4">
        <p role="alert" class="text-body-sm text-danger-fg">{{ listError }}</p>
        <el-button @click="load()">重试</el-button>
      </div>
      <p v-else role="status" class="py-4 text-body-sm text-ink-caption">正在读取库存…</p>
    </template>
    <template #table>
      <AdminEmptyState
        v-if="!rows.length"
        icon="ph:toolbox"
        :title="appliedQuery ? '未找到匹配的备件' : filter === 'low' ? '暂无低库存备件' : '暂无备件'"
      />
      <div v-else class="overflow-x-auto" :aria-busy="loading">
        <table class="w-full text-left text-body-sm">
          <caption class="sr-only">
            库存备件台账
          </caption>
          <thead class="border-b border-line text-ink-caption">
            <tr>
              <th scope="col" class="p-3">物品规格</th>
              <th scope="col" class="p-3">当前库存</th>
              <th scope="col" class="p-3">状态</th>
              <th scope="col" class="p-3">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in rows" :key="item.id" class="border-b border-line last:border-b-0">
              <th scope="row" class="p-3 font-normal">
                <button
                  type="button"
                  class="break-words rounded-control text-left font-semibold text-link hover:underline focus-visible:shadow-focus"
                  @click="openJournal(item)"
                >
                  {{ item.name }}
                </button>
                <p class="mt-1 break-words text-caption text-ink-caption">
                  {{ [item.skuCode, item.spec].filter(Boolean).join(' · ') }}
                </p>
              </th>
              <td class="p-3">
                <strong class="whitespace-nowrap">{{ item.onHand }} {{ item.unit }}</strong>
                <p class="mt-1 whitespace-nowrap text-caption text-ink-caption">预警阈值 {{ item.lowThreshold }}</p>
              </td>
              <td class="whitespace-nowrap p-3">
                <el-tag v-if="!item.enabled" type="info" effect="plain">已停用</el-tag>
                <el-tag v-else-if="item.lowStock" type="warning" effect="plain">低库存</el-tag>
                <span v-else class="text-caption text-ink-caption">正常</span>
              </td>
              <td class="p-3">
                <div class="flex flex-wrap items-center gap-2">
                  <el-button size="small" :disabled="!item.enabled || retryingPending" @click="openMovement(item)"
                    >出入库</el-button
                  >
                  <el-button size="small" :disabled="retryingPending" @click="openCatalog(item)">编辑</el-button>
                  <el-button text size="small" @click="openJournal(item)">查看流水</el-button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </template>
    <el-drawer
      v-model="journalOpen"
      :title="selected ? selected.name + ' · 库存流水' : '库存流水'"
      size="min(560px,100vw)"
    >
      <div v-if="selected" class="space-y-3">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <p class="break-words text-body-sm text-ink-caption">
            {{ [selected.skuCode, selected.spec, selected.unit].filter(Boolean).join(' · ') }}
          </p>
          <el-button :disabled="!selected.enabled || retryingPending" @click="openMovement(selected)"
            >登记出入库</el-button
          >
        </div>
        <p v-if="journalBusy" role="status" class="text-body-sm text-ink-caption">正在读取流水…</p>
        <div v-else-if="journalError" class="flex flex-wrap items-center gap-2">
          <p role="alert" class="text-body-sm text-danger-fg">{{ journalError }}</p>
          <el-button @click="readJournal()">重试</el-button>
        </div>
        <AdminEmptyState v-else-if="!journal.length" icon="ph:list" title="暂无库存流水" />
        <ol v-else class="space-y-3">
          <li v-for="row in journal" :key="row.id" class="space-y-2 rounded-control border border-line p-3">
            <div class="flex flex-wrap items-center justify-between gap-2">
              <h3 class="font-semibold">{{ movementNames[row.type] }}</h3>
              <time :datetime="row.happenedAt" class="text-caption text-ink-caption">{{
                formatTime(row.happenedAt)
              }}</time>
            </div>
            <p class="text-body-sm">
              <strong :class="row.direction === 'IN' ? 'text-success-fg' : 'text-ink'">
                {{ row.direction === 'IN' ? '+' : '−' }}{{ row.quantity }} {{ row.unit }}
              </strong>
              <span class="ml-2 text-ink-secondary">库存 {{ row.beforeQty }} → {{ row.afterQty }}</span>
            </p>
            <p v-if="row.actorName || row.reason" class="break-words text-caption text-ink-secondary">
              {{ [row.actorName, row.reason].filter(Boolean).join(' · ') }}
            </p>
            <p v-if="row.originalMovementId" class="text-caption text-ink-caption">
              原出库流水 #{{ row.originalMovementId }}
            </p>
            <div class="flex flex-wrap items-center justify-between gap-2">
              <RouterLink
                v-if="row.ticketId && /^\d+$/.test(row.ticketId) && auth.user?.roles.includes('ADMIN')"
                :to="{ name: 'admin-tickets', params: { id: row.ticketId } }"
                class="rounded-control text-body-sm text-link hover:underline focus-visible:shadow-focus"
                >查看工单 {{ row.ticketNo || row.ticketId }}</RouterLink
              >
              <el-button
                v-if="canReturn(row)"
                text
                :disabled="!selected.enabled || retryingPending"
                @click="openMovement(selected, row)"
                >登记实物退料</el-button
              >
            </div>
          </li>
        </ol>
        <el-pagination
          v-if="journalTotal > journalSize"
          :current-page="journalPage"
          :page-size="journalSize"
          :total="journalTotal"
          :disabled="journalBusy"
          layout="prev, pager, next"
          :pager-count="5"
          @current-change="readJournal"
        />
      </div>
    </el-drawer>

    <el-dialog
      v-model="editOpen"
      class="reference-dialog"
      width="min(500px,92vw)"
      align-center
      :show-close="!saving"
      :close-on-click-modal="false"
      :close-on-press-escape="!saving"
    >
      <template #header="{ titleId }">
        <AdminDialogHeading
          :id="titleId"
          :title="editItem ? '编辑备件规格' : '新建备件规格'"
          :subtitle="editItem ? '库存数量请通过出入库单独登记。' : '新规格初始库存为 0，保存后可登记入库。'"
          icon="ph:toolbox"
        />
      </template>
      <el-form label-position="top" :disabled="saving" @submit.prevent="saveCatalog">
        <el-form-item label="备件编码" required>
          <el-input v-model="catalogForm.skuCode" maxlength="64" :disabled="!!editItem" placeholder="例如 LAMP-T8" />
        </el-form-item>
        <el-form-item label="备件名称" required>
          <el-input v-model="catalogForm.name" maxlength="100" />
        </el-form-item>
        <el-form-item label="规格">
          <el-input v-model="catalogForm.spec" maxlength="120" placeholder="例如 T8 · 18W" />
        </el-form-item>
        <el-form-item label="单位" required>
          <el-input v-model="catalogForm.unit" maxlength="16" :disabled="!!editItem" placeholder="例如 支" />
        </el-form-item>
        <el-form-item label="低库存阈值" required>
          <el-input-number v-model="catalogForm.lowThreshold" :min="0" :max="INVENTORY_MAX_QUANTITY" :precision="0" />
          <p class="w-full text-caption text-ink-caption">库存低于阈值时预警。设为 0 不预警。</p>
        </el-form-item>
        <el-form-item v-if="editItem" label="启用状态">
          <el-switch v-model="catalogForm.enabled" :disabled="editItem.onHand > 0 && editItem.enabled" />
          <p v-if="editItem.onHand > 0 && editItem.enabled" class="ml-2 text-caption text-ink-caption">
            仍有库存，暂不能停用。
          </p>
        </el-form-item>
        <p v-if="formError" role="alert" class="text-body-sm text-danger-fg">{{ formError }}</p>
      </el-form>
      <template #footer>
        <el-button :disabled="saving" @click="editOpen = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveCatalog">保存规格</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="movementOpen"
      class="reference-dialog"
      width="min(500px,92vw)"
      append-to-body
      align-center
      :show-close="!moving"
      :close-on-click-modal="false"
      :close-on-press-escape="!moving"
    >
      <template #header="{ titleId }">
        <AdminDialogHeading
          :id="titleId"
          :title="retryingPending ? '确认原库存操作' : origin ? '登记实物退料' : '登记出入库'"
          :subtitle="
            movementItem
              ? [movementItem.name, movementItem.spec].filter(Boolean).join(' · ')
              : '重新核对原登记结果，不会重复记账。'
          "
          icon="ph:tray"
        />
      </template>
      <el-form label-position="top" :disabled="moving || retryingPending" @submit.prevent="saveMovement">
        <p v-if="retryingPending && !movementItem" class="mb-3 text-caption text-ink-caption">
          库存规格 #{{ pending?.itemId
          }}<span v-if="pending?.originalMovementId"> · 原出库 #{{ pending.originalMovementId }}</span>
        </p>
        <el-form-item label="类型" required>
          <p v-if="origin || retryingPending" class="text-body-sm">{{ movementNames[movementForm.type] }}</p>
          <el-select v-else v-model="movementForm.type">
            <el-option v-for="type in movementChoices" :key="type" :value="type" :label="movementNames[type]" />
          </el-select>
        </el-form-item>
        <p v-if="origin" class="mb-3 text-caption text-ink-caption">
          原出库 #{{ origin.id }} · {{ origin.quantity }} {{ origin.unit }}，页面不会自动退料。
        </p>
        <el-form-item label="数量" required>
          <el-input-number
            v-model="movementForm.quantity"
            :min="1"
            :max="origin?.quantity ?? INVENTORY_MAX_QUANTITY"
            :precision="0"
          />
          <span v-if="movementItem" class="ml-2 text-caption text-ink-caption">{{ movementItem.unit }}</span>
        </el-form-item>
        <el-form-item label="操作原因" :required="reasonRequired">
          <el-input v-model="movementForm.reason" type="textarea" :rows="2" maxlength="300" show-word-limit />
        </el-form-item>
      </el-form>
      <p v-if="movementError" role="alert" class="text-body-sm text-danger-fg">{{ movementError }}</p>
      <template #footer>
        <el-button :disabled="moving" @click="movementOpen = false">{{
          retryingPending ? '稍后确认' : '取消'
        }}</el-button>
        <el-button type="primary" :loading="moving" :disabled="!retryingPending && !movementItem" @click="saveMovement">
          {{ retryingPending ? '用原请求确认' : '确认登记' }}
        </el-button>
      </template>
    </el-dialog>
  </AdminDirectoryLayout>
</template>
