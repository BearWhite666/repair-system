import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'
import AuthShell from '@/components/auth/AuthShell.vue'

describe('AuthShell', () => {
  it('渲染品牌区、副标题与两个插槽', () => {
    const wrapper = mount(AuthShell, {
      props: { brandSubtitle: '报修 · 派单 · 追踪' },
      slots: {
        default: '<p>表单内容</p>',
        brand: '<span>进度实时可见</span>',
      },
      global: {
        stubs: { Icon: true },
      },
    })

    expect(wrapper.text()).toContain('校园报修平台')
    expect(wrapper.text()).toContain('报修 · 派单 · 追踪')
    expect(wrapper.text()).toContain('表单内容')
    expect(wrapper.text()).toContain('进度实时可见')
  })

  it('登录与改密使用不同的卡片宽度', () => {
    const login = mount(AuthShell, {
      props: { variant: 'login' },
      global: { stubs: { Icon: true } },
    })
    const change = mount(AuthShell, {
      props: { variant: 'change' },
      global: { stubs: { Icon: true } },
    })

    expect(login.find('section').classes()).toContain('md:max-w-[360px]')
    expect(change.find('section').classes()).toContain('md:max-w-[400px]')
  })
})
