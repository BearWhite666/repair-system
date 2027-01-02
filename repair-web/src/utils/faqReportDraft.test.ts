import { afterEach, describe, expect, it } from 'vitest'
import {
  acceptFaqReportConflicts,
  consumeFaqReportDraft,
  createFaqReportDraft,
  createAssistantReportDraft,
  planFaqReportDraft,
  prepareAssistantDescription,
  revokeFaqReportDraft,
} from './faqReportDraft'
const blank = { categoryId: '', buildingCode: '', room: '', title: '', description: '' }
const options = { categories: [{ id: '1', name: '测试' }], buildings: [{ code: 'A', name: 'A', campus: '校区' }] }
afterEach(revokeFaqReportDraft)

describe('帮助中心草稿', () => {
  it('只消费一次，过期与不同会话不可重放', () => {
    const id = createFaqReportDraft(1, 'session-1', { title: '测试' }, undefined, 0)
    expect(consumeFaqReportDraft(id, 1, 'session-1', 100)?.suggestion.title).toBe('测试')
    expect(consumeFaqReportDraft(id, 1, 'session-1', 101)).toBeUndefined()
    const old = createFaqReportDraft(1, 'session-1', { title: '测试' }, undefined, 0)
    expect(consumeFaqReportDraft(old, 1, 'session-2', 100)).toBeUndefined()
    const expired = createFaqReportDraft(1, 'session-1', {}, undefined, 0)
    expect(consumeFaqReportDraft(expired, 1, 'session-1', 300001)).toBeUndefined()
  })
  it('只补空字段，过滤失效分类，已有标题需要显式选择', () => {
    const existing = { ...blank, title: '用户填写' }
    const plan = planFaqReportDraft({ categoryId: '9', title: '建议', description: '补充' }, existing, options)
    expect(plan).toMatchObject({
      fields: { description: '补充' },
      conflicts: { title: '建议' },
      skipped: ['categoryId'],
    })
    expect(acceptFaqReportConflicts({ ...existing, title: '刚刚修改' }, existing, plan.conflicts)).toEqual({})
    expect(acceptFaqReportConflicts(existing, existing, plan.conflicts)).toEqual({ title: '建议' })
  })
  it('未验证的地点不预填，避免拆开已有房间和新楼栋', () => {
    const unknown = planFaqReportDraft({ buildingCode: 'X', room: '101' }, blank, options)
    expect(unknown.fields).toEqual({})
    const occupied = planFaqReportDraft({ buildingCode: 'A' }, { ...blank, room: '旧房间' }, options)
    expect(occupied.fields).toEqual({})
    expect(occupied.conflicts).toEqual({})
  })
})

describe('诊断草稿交接', () => {
  it('智能体创建的正文独立保持原样，未创建草稿时只使用真实原话且遵守字数上限', () => {
    const observations = ['最早现象：' + '🧊'.repeat(500), '最新补充：' + '水'.repeat(500)]
    expect(prepareAssistantDescription('智能体正文。', observations, true)).toEqual({
      description: '智能体正文。',
      truncated: false,
    })
    const fallback = prepareAssistantDescription('不是智能体生成的正文', observations, false)
    expect(Array.from(fallback.description)).toHaveLength(1000)
    expect(fallback.description).toContain(observations[1])
    expect(fallback.description).not.toContain('不是智能体生成')
    expect(fallback.truncated).toBe(true)
    const long = prepareAssistantDescription('🧊'.repeat(1500), observations, true)
    expect(Array.from(long.description)).toHaveLength(1000)
    expect(long.description).not.toContain('最新补充')
    expect(long.truncated).toBe(true)
  })
  it('仅消费本会话中原始照片和高优建议，不持久化、不重复消费', () => {
    const file = new File(['x'], 'photo.jpg', { type: 'image/jpeg' })
    const nonce = createAssistantReportDraft(
      1,
      's',
      {
        title: '建议标题',
        description: '模型正文',
        priority: 'HIGH',
        buildingCode: 'A',
        room: '301室',
        createdByAgent: true,
      },
      [file],
      0,
      '用户原话',
    )
    expect(consumeFaqReportDraft(nonce, 1, 's', 50)).toMatchObject({
      source: 'assistant',
      priority: 'HIGH',
      photos: [file],
      suggestion: { title: '建议标题', description: '模型正文', buildingCode: 'A', room: '301室' },
      conversation: '用户原话',
      createdByAgent: true,
    })
    expect(consumeFaqReportDraft(nonce, 1, 's', 51)).toBeUndefined()
    const wrong = createAssistantReportDraft(1, 's', {}, [file], 0)
    expect(consumeFaqReportDraft(wrong, 2, 's', 50)).toBeUndefined()
  })
})
