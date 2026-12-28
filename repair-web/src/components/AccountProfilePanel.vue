<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import UserAvatar from '@/components/UserAvatar.vue'
import { useAuthStore } from '@/stores/auth'
import { useProfileStore } from '@/stores/profile'

const auth = useAuthStore()
const profile = useProfileStore()
const noLabel = computed(() =>
  profile.data?.personType === 'STUDENT' ? '学号' : profile.data?.personType === 'STAFF' ? '工号' : '学工号',
)
const orgLabel = computed(() => (profile.data?.personType === 'STUDENT' ? '所属学院 / 院系' : '所属部门'))
const roleNames: Record<string, string> = { REPORTER: '报修人', WORKER: '维修工', ADMIN: '管理员' }
const roleLabel = computed(() => profile.data?.roles.map((role) => roleNames[role] ?? role).join('、'))
const phone = ref('')
const email = ref('')
const saving = ref(false)
const uploading = ref(false)
const error = ref('')
const avatarError = ref('')
const fileInput = ref<HTMLInputElement>()

watch(
  [() => profile.data?.phone, () => profile.data?.email],
  ([nextPhone, nextEmail]) => {
    phone.value = nextPhone ?? ''
    email.value = nextEmail ?? ''
  },
  { immediate: true },
)

const dirty = computed(
  () => phone.value.trim() !== (profile.data?.phone ?? '') || email.value.trim() !== (profile.data?.email ?? ''),
)

async function save() {
  if (!dirty.value || saving.value || !profile.available) return
  const values = { phone: phone.value.trim(), email: email.value.trim() }
  error.value = ''
  if (
    values.phone &&
    (!/^[0-9()+ -]{1,32}$/.test(values.phone) || !/^[0-9]{5,15}$/.test(values.phone.replace(/[^0-9]/g, '')))
  ) {
    error.value = '请输入有效的手机号码。'
    return
  }
  if (values.email && (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(values.email) || values.email.length > 254)) {
    error.value = '请输入有效的电子邮箱。'
    return
  }
  saving.value = true
  const session = auth.token
  try {
    await profile.saveContact(values)
    if (session === auth.token) ElMessage.success('联系方式已保存')
  } catch (failure) {
    if (session === auth.token) error.value = failure instanceof Error ? failure.message : '保存失败，请重试。'
  } finally {
    saving.value = false
  }
}

async function pickAvatar(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file || uploading.value || !profile.available) return
  avatarError.value = ''
  if (!file.size || file.size > 2 * 1024 * 1024 || !['image/png', 'image/jpeg'].includes(file.type)) {
    avatarError.value = '请选择 2 MiB 以内的 PNG 或 JPG 图片。'
    return
  }
  uploading.value = true
  const session = auth.token
  try {
    const visible = await profile.saveAvatar(file)
    if (session === auth.token) {
      if (visible) ElMessage.success('头像已更换')
      else ElMessage.warning('头像已保存，暂时无法更新预览，请刷新查看。')
    }
  } catch (failure) {
    if (session === auth.token)
      avatarError.value = failure instanceof Error ? failure.message : '头像上传失败，请重试。'
  } finally {
    uploading.value = false
  }
}
</script>

<template>
  <section
    v-if="profile.data"
    class="min-w-0 rounded-table border border-line bg-surface p-4 md:p-page"
    aria-labelledby="account-profile-title"
  >
    <h2 id="account-profile-title" class="border-b border-line pb-4 text-title font-semibold">个人资料</h2>
    <div class="flex flex-wrap items-center gap-4 border-b border-line py-5 md:gap-6">
      <span class="text-body-sm text-ink-caption md:w-20">头像</span>
      <UserAvatar
        :name="profile.data.displayName"
        :identity="auth.user?.id ?? profile.data.employeeNo"
        :photo="profile.avatarUrl"
        large
      />
      <el-button :loading="uploading" class="min-h-touch md:min-h-0" @click="fileInput?.click()">更换头像</el-button>
      <input
        ref="fileInput"
        type="file"
        accept="image/png,image/jpeg"
        class="hidden"
        aria-label="上传头像"
        @change="pickAvatar"
      />
      <p v-if="avatarError" role="alert" class="w-full text-body-sm text-danger-fg">{{ avatarError }}</p>
    </div>
    <dl class="grid grid-cols-2 gap-x-4 gap-y-4 border-b border-line py-5">
      <div class="min-w-0">
        <dt class="text-body-sm text-ink-caption">姓名</dt>
        <dd class="break-words">{{ profile.data.displayName }}</dd>
      </div>
      <div class="min-w-0">
        <dt class="text-body-sm text-ink-caption">身份</dt>
        <dd class="break-words">{{ roleLabel || '未登记' }}</dd>
      </div>
      <div class="min-w-0">
        <dt class="text-body-sm text-ink-caption">{{ noLabel }}</dt>
        <dd class="break-words">{{ profile.data.employeeNo }}</dd>
      </div>
      <div class="min-w-0">
        <dt class="text-body-sm text-ink-caption">{{ orgLabel }}</dt>
        <dd class="break-words">{{ profile.data.department || '未登记' }}</dd>
      </div>
    </dl>
    <el-form id="contact" class="pt-5" label-position="top" aria-labelledby="contact-title" @submit.prevent="save">
      <h3 id="contact-title" class="mb-3 text-title font-semibold">联系方式</h3>
      <div class="grid gap-x-4 sm:grid-cols-2">
        <el-form-item label="手机号码">
          <el-input
            v-model="phone"
            :maxlength="32"
            inputmode="tel"
            autocomplete="tel"
            placeholder="选填"
            aria-label="手机号码"
            @input="error = ''"
          />
        </el-form-item>
        <el-form-item label="电子邮箱">
          <el-input
            v-model="email"
            :maxlength="254"
            inputmode="email"
            autocomplete="email"
            placeholder="选填"
            aria-label="电子邮箱"
            @input="error = ''"
          />
        </el-form-item>
      </div>
      <p v-if="error" role="alert" class="mb-3 text-body-sm text-danger-fg">{{ error }}</p>
      <div class="flex justify-end">
        <el-button
          type="primary"
          native-type="submit"
          class="min-h-touch md:min-h-0"
          :disabled="!dirty"
          :loading="saving"
          >保存修改</el-button
        >
      </div>
    </el-form>
  </section>
</template>
