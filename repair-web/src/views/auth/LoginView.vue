<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import arrowRight from '@iconify-icons/ph/arrow-right'
import type { FormInstance, FormRules } from 'element-plus'
import AuthShell from '@/components/auth/AuthShell.vue'
import { loginDestination } from '@/router/landing'
import { useAuthStore } from '@/stores/auth'

interface Highlight {
  icon: string
  text: string
}

const highlights: Highlight[] = [
  { icon: 'ph:eye', text: '进度追踪' },
  { icon: 'ph:timer', text: '超时升级' },
  { icon: 'ph:seal-check', text: '验收评价' },
]

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()
const formRef = ref<FormInstance>()
const submitting = ref(false)
const errorMessage = ref('')

const form = reactive({
  employeeNo: '',
  password: '',
})

const rules: FormRules = {
  employeeNo: [
    { required: true, message: '请输入学号 / 工号', trigger: 'blur' },
    { pattern: /^[0-9]{13}$/, message: '学号 / 工号必须为13位数字', trigger: 'blur' },
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 8, max: 64, message: '密码长度为 8–64 位', trigger: 'blur' },
  ],
}

/**
 * 校验表单并登录，首登先改密，其余进入有权访问的业务页面。
 */
async function submit() {
  if (submitting.value) {
    return
  }
  submitting.value = true
  errorMessage.value = ''
  try {
    const valid = await formRef.value?.validate().catch(() => false)
    if (!valid) {
      return
    }
    const result = await auth.login(form.employeeNo, form.password)
    if (result.user.mustChangePassword) {
      await router.replace({ name: 'change-password' })
    } else {
      await router.replace(loginDestination(route.query.redirect, result.user))
    }
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '登录失败，请稍后重试'
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <AuthShell>
    <template #brand>
      <p
        v-for="item in highlights"
        :key="item.icon"
        class="flex flex-col items-center gap-2 text-body-sm text-ink-secondary lg:flex-row lg:text-body"
      >
        <Icon :icon="item.icon" class="h-5 w-5 shrink-0 text-link" aria-hidden="true" />
        {{ item.text }}
      </p>
    </template>

    <header class="login-header mb-6">
      <h1 class="text-display font-bold text-ink md:text-page-title">欢迎登录</h1>
      <p class="mt-2 text-body text-ink-caption">请使用管理员分配的账号登录</p>
    </header>

    <el-form
      ref="formRef"
      class="login-form"
      :model="form"
      :rules="rules"
      label-position="top"
      hide-required-asterisk
      @submit.prevent="submit"
    >
      <el-form-item label="学号 / 工号" prop="employeeNo">
        <el-input
          v-model="form.employeeNo"
          size="large"
          autocomplete="username"
          aria-required="true"
          inputmode="numeric"
          placeholder="请输入13位数字学号 / 工号"
          :aria-describedby="
            formRef?.getField('employeeNo')?.validateState === 'error' ? 'login-number-error' : undefined
          "
        >
          <template #prefix>
            <Icon icon="ph:user-circle" class="h-5 w-5 text-ink-caption" aria-hidden="true" />
          </template>
        </el-input>
        <template #error="{ error }">
          <p id="login-number-error" role="alert" class="el-form-item__error">{{ error }}</p>
        </template>
      </el-form-item>
      <el-form-item label="密码" prop="password">
        <el-input
          v-model="form.password"
          size="large"
          type="password"
          show-password
          autocomplete="current-password"
          aria-required="true"
          placeholder="请输入密码"
          :aria-describedby="
            formRef?.getField('password')?.validateState === 'error' ? 'login-password-error' : undefined
          "
        >
          <template #prefix>
            <Icon icon="ph:lock-key" class="h-5 w-5 text-ink-caption" aria-hidden="true" />
          </template>
        </el-input>
        <template #error="{ error }">
          <p id="login-password-error" role="alert" class="el-form-item__error">{{ error }}</p>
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

      <el-button class="mt-2 w-full" type="primary" size="large" native-type="submit" :loading="submitting">
        登录
        <Icon v-if="!submitting" :icon="arrowRight" class="ml-2 h-5 w-5" aria-hidden="true" />
      </el-button>
    </el-form>

    <template #footer>
      <p class="mt-6 flex items-start gap-2 border-t border-line-divider pt-4 text-caption text-ink-caption">
        <Icon icon="ph:info" class="h-4 w-4 shrink-0" aria-hidden="true" />
        <span class="text-pretty">首次登录需修改初始密码。账号问题请联系管理员。</span>
      </p>
    </template>
  </AuthShell>
</template>

<style scoped>
.login-form :deep(.el-form-item__label) {
  color: var(--bx-text-primary);
  font-weight: var(--bx-font-semibold);
}

.login-form :deep(.el-input__wrapper) {
  background-color: var(--bx-color-field);
}

/* 覆盖浏览器自动填充底色，保留外层的聚焦和校验边框。 */
.login-form :deep(.el-input__inner:is(:autofill, :-webkit-autofill)) {
  box-shadow: var(--bx-shadow-input-autofill);
  -webkit-text-fill-color: var(--bx-text-primary);
}

.login-form :deep(.el-form-item:not(.is-error, .is-success) .el-input__wrapper:not(.is-focus)) {
  box-shadow: var(--bx-shadow-input-hover);
}

.login-form :deep(.el-form-item:not(.is-error, .is-success) .el-input__wrapper:not(.is-focus):hover) {
  box-shadow: var(--bx-shadow-input-focus);
}

@media (pointer: coarse) {
  .login-form :deep(.el-input__wrapper),
  .login-form .el-button {
    min-height: var(--bx-size-touch);
  }
}

@media (max-height: 480px) {
  .login-header {
    margin-bottom: var(--bx-space-3);
  }

  .login-form .el-button {
    margin-top: 0;
  }
}
</style>
