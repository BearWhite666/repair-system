<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import type { FormInstance, FormRules } from 'element-plus'
import AuthShell from '@/components/auth/AuthShell.vue'
import { loginDestination } from '@/router/landing'
import { useAuthStore } from '@/stores/auth'

interface Highlight {
  icon: string
  text: string
}

const highlights: Highlight[] = [
  { icon: 'ph:eye', text: '进度实时可见' },
  { icon: 'ph:timer', text: '超时自动升级' },
  { icon: 'ph:seal-check', text: '验收评价闭环' },
]

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()
const formRef = ref<FormInstance>()
const submitting = ref(false)
const errorMessage = ref('')

const form = reactive({
  username: '',
  password: '',
})

const rules: FormRules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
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
    const result = await auth.login(form.username.trim(), form.password)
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
      <p v-for="item in highlights" :key="item.icon" class="flex items-center gap-3 text-body-sm text-ink-secondary">
        <Icon :icon="item.icon" class="h-5 w-5 shrink-0 text-link" aria-hidden="true" />
        {{ item.text }}
      </p>
    </template>

    <header class="mb-6">
      <h1 class="text-page-title font-bold text-ink">登录</h1>
      <p class="mt-2 text-body-sm text-ink-secondary">使用管理员分配的账号登录。</p>
    </header>

    <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="submit">
      <el-form-item label="用户名" prop="username">
        <el-input v-model="form.username" size="large" autocomplete="username" placeholder="学号 / 工号" />
      </el-form-item>
      <el-form-item label="密码" prop="password">
        <el-input
          v-model="form.password"
          size="large"
          type="password"
          show-password
          autocomplete="current-password"
          placeholder="请输入密码"
        />
      </el-form-item>

      <div
        v-if="errorMessage"
        role="alert"
        class="mb-4 flex items-start gap-2 rounded-md border border-line-danger bg-danger-bg px-3 py-2 text-body-sm text-danger-fg"
      >
        <Icon icon="ph:warning-circle" class="mt-0.5 h-[18px] w-[18px] shrink-0" aria-hidden="true" />
        <span>{{ errorMessage }}</span>
      </div>

      <el-button class="w-full" type="primary" size="large" native-type="submit" :loading="submitting">
        登录
      </el-button>
    </el-form>

    <template #footer>
      <p class="mt-4 text-caption text-ink-caption">首次登录需修改初始密码；账号问题请联系管理员。</p>
    </template>
  </AuthShell>
</template>
