<script setup lang="ts">
import { reactive, ref } from 'vue'
import { Icon } from '@iconify/vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { useAuthStore } from '@/stores/auth'

defineProps<{ firstLogin?: boolean }>()
const emit = defineEmits<{ changed: [] }>()
const auth = useAuthStore()
const formRef = ref<FormInstance>()
const submitting = ref(false)
const errorMessage = ref('')

const form = reactive({
  oldPassword: '',
  newPassword: '',
  confirmPassword: '',
})
const fieldError = ref('')
const oldPasswordError = ref('')

const rules: FormRules = {
  oldPassword: [{ required: true, message: '请输入当前密码', trigger: 'blur' }],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 8, max: 64, message: '密码长度为 8–64 位', trigger: 'blur' },
    {
      validator: (_rule, value, callback) => {
        const classes = [/[A-Z]/, /[a-z]/, /[0-9]/, /[^A-Za-z0-9]/].filter((pattern) => pattern.test(value)).length
        if (classes < 3) {
          callback(new Error('至少包含大写、小写、数字、符号中的三类'))
          return
        }
        if (String(value).toLowerCase() === (auth.user?.username ?? '').toLowerCase()) {
          callback(new Error('新密码不能等于用户名'))
          return
        }
        if (value === form.oldPassword) {
          callback(new Error('新密码不能与当前密码相同'))
          return
        }
        callback()
      },
      trigger: 'blur',
    },
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (_rule, value, callback) => {
        if (value !== form.newPassword) {
          callback(new Error('两次输入的密码不一致'))
          return
        }
        callback()
      },
      trigger: 'blur',
    },
  ],
}

/**
 * 校验后调用同一改密接口；首次登录与个人设置共用服务端会话轮换。
 */
async function submit() {
  if (submitting.value) {
    return
  }
  submitting.value = true
  errorMessage.value = ''
  fieldError.value = ''
  oldPasswordError.value = ''
  try {
    const valid = await formRef.value?.validate().catch(() => false)
    if (!valid) {
      return
    }
    await auth.changePassword(form.oldPassword, form.newPassword)
    ElMessage.success('密码已修改')
    Object.assign(form, { oldPassword: '', newPassword: '', confirmPassword: '' })
    formRef.value?.clearValidate()
    emit('changed')
  } catch (error) {
    const message = error instanceof Error ? error.message : '修改失败，请稍后重试'
    if ((error as { reason?: string }).reason === 'BAD_CREDENTIALS') {
      oldPasswordError.value = message
    } else if ((error as { code?: number }).code === 40001) {
      fieldError.value = message
    } else {
      errorMessage.value = message
    }
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="submit">
    <el-form-item label="当前密码" prop="oldPassword" :error="oldPasswordError">
      <el-input
        v-model="form.oldPassword"
        size="large"
        type="password"
        show-password
        autocomplete="current-password"
        placeholder="请输入当前密码"
        @input="oldPasswordError = ''"
        :aria-describedby="
          formRef?.getField('oldPassword')?.validateState === 'error' ? 'old-password-error' : undefined
        "
      />
      <template #error="{ error }">
        <div id="old-password-error" role="alert" class="el-form-item__error">{{ error }}</div>
      </template>
    </el-form-item>
    <el-form-item label="新密码" prop="newPassword" :error="fieldError">
      <el-input
        v-model="form.newPassword"
        size="large"
        type="password"
        show-password
        autocomplete="new-password"
        placeholder="8–64 位，至少三类字符"
        :aria-describedby="
          formRef?.getField('newPassword')?.validateState === 'error'
            ? 'password-rule new-password-error'
            : 'password-rule'
        "
        @input="fieldError = ''"
      />
      <template #error="{ error }">
        <div id="new-password-error" role="alert" class="el-form-item__error">{{ error }}</div>
      </template>
    </el-form-item>
    <el-form-item label="确认新密码" prop="confirmPassword">
      <el-input
        v-model="form.confirmPassword"
        size="large"
        type="password"
        show-password
        autocomplete="new-password"
        placeholder="请再次输入新密码"
        :aria-describedby="
          formRef?.getField('confirmPassword')?.validateState === 'error'
            ? 'password-rule confirm-password-error'
            : 'password-rule'
        "
      />
      <template #error="{ error }">
        <div id="confirm-password-error" role="alert" class="el-form-item__error">{{ error }}</div>
      </template>
    </el-form-item>

    <div
      v-if="errorMessage"
      role="alert"
      class="mb-4 flex items-start gap-2 rounded-md border border-line-danger bg-danger-bg px-3 py-2 text-body-sm text-danger-fg"
    >
      <Icon icon="ph:warning-circle" class="mt-0.5 h-[18px] w-[18px] shrink-0" aria-hidden="true" />
      <span>{{ errorMessage }}</span>
    </div>

    <p id="password-rule" class="mb-4 text-caption text-ink-caption">
      8–64 位，至少包含大写、小写、数字、符号中的三类；不得与用户名或当前密码相同。
    </p>

    <el-button
      :class="firstLogin ? 'w-full' : 'min-h-touch md:min-h-0'"
      type="primary"
      size="large"
      native-type="submit"
      :loading="submitting"
    >
      {{ firstLogin ? '保存并进入' : '修改密码' }}
    </el-button>
  </el-form>
</template>
