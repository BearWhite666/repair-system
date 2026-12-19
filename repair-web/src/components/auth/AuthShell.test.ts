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

  it('仅登录页显示装饰性校园插画，改密页保留原有卡片宽度与安全说明', () => {
    const login = mount(AuthShell, {
      props: { variant: 'login' },
      global: { stubs: { Icon: true } },
    })
    const change = mount(AuthShell, {
      props: { variant: 'change', brandSubtitle: '首次登录 · 设置新密码' },
      slots: { brand: '<p>初始密码只用于本次登录</p>' },
      global: { stubs: { Icon: true } },
    })

    expect(login.find('section').classes()).toContain('md:max-w-[360px]')
    expect(login.get('.campus-scene').attributes('aria-hidden')).toBe('true')
    expect(login.text()).toContain('让校园报修更简单')
    expect(change.find('section').classes()).toContain('md:max-w-[400px]')
    expect(change.find('.campus-scene').exists()).toBe(false)
    expect(change.text()).toContain('首次登录 · 设置新密码')
    expect(change.text()).toContain('初始密码只用于本次登录')
  })
})
