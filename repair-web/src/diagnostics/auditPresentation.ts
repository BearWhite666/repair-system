import type { AuditDetail, AuditRow, DiagnosticEvent } from '@/api/auditDiagnostics'

const actions: Record<string, string> = {
  LOGIN: '登录',
  LOGOUT: '退出登录',
  CHANGE_PASSWORD: '修改密码',
  AUDIT_EXPORT: '导出审计记录',
  AUDIT_ACCESS: '访问操作审计',
  SECURITY_WRITE_DENIED: '提交受限操作',
  REPORT_CREATE: '提交报修',
  REPAIR_COMPLETED: '完成维修',
  TICKET_CONFIRMED: '确认工单验收',
  TICKET_AUTO_CONFIRMED: '自动确认工单验收',
  TICKET_REWORK: '打回维修',
  TICKET_REWORK_REQUESTED: '申请返工',
  TICKET_REVIEW_CREATED: '提交工单评价',
  REVIEW_FOLLOWUP_CLOSED: '处理低分回访',
  SLA_POLICY_CHANGED: '修改超时策略',
  INVENTORY_ITEM_CREATED: '新建备件规格',
  INVENTORY_ITEM_UPDATED: '修改备件档案',
  INVENTORY_MANUAL_IN: '登记备件入库',
  INVENTORY_MANUAL_OUT: '登记备件出库',
  INVENTORY_COUNT_ADJUST: '调整盘点库存',
  INVENTORY_RETURN: '登记退料',
  NOTICE_HIDE: '删除已读通知',
  DISPATCH: '派单',
  DISPATCH_WORKER_SETUP: '更新维修工资格',
  EMERGENCY_DUTY_SAVE: '调整险情值班',
  TASK_REQUESTED: '发起调度申请',
  TASK_REQUEST_APPROVED: '通过调度申请',
  TASK_REQUEST_REJECTED: '驳回调度申请',
  TASK_REQUEST_EXPIRED: '关闭过期调度申请',
  TASK_RETURNED: '退回工单',
  TASK_REASSIGNED: '改派工单',
  USER_CREATE: '创建用户',
  USER_IMPORT_CREATE: '导入用户',
  USER_UPDATE: '更新用户资料',
  USER_ROLE_CHANGE: '变更用户角色',
  USER_STATUS_CHANGE: '变更用户状态',
  USER_PASSWORD_RESET: '重置用户密码',
  CATEGORY_CREATE: '新增故障分类',
  CATEGORY_UPDATE: '修改故障分类',
  CATEGORY_ENABLE: '启用故障分类',
  CATEGORY_DISABLE: '停用故障分类',
  CATEGORY_DELETE: '删除故障分类',
  KB_CREATE_DRAFT: '新建知识草稿',
  KB_UPDATE_DRAFT: '更新知识草稿',
  KB_PUBLISH: '发布知识条目',
  KB_DISABLE: '停用知识条目',
  KB_RESTORE: '恢复知识条目',
  KB_DELETE_DRAFT: '删除知识草稿',
  KB_INDEX_REBUILD: '重建知识库索引',
}

const resources: Record<string, string> = {
  TICKET: '工单',
  USER: '用户',
  USER_ACCOUNT: '账号',
  CATEGORY: '故障分类',
  NOTIFICATION: '通知',
  WORKER: '维修工',
  EMERGENCY_DUTY: '值班安排',
  AUDIT_LOG: '操作审计',
  TICKET_REVIEW: '工单评价',
  REVIEW_FOLLOWUP: '低分回访',
  SLA_POLICY: '超时策略',
  INVENTORY_ITEM: '库存物料',
  KB_ADMIN: '知识库管理',
  KB_FAQ: '常见问题',
  KB_ACTION: '安全自助操作',
  KB_INDEX: '知识库索引',
}

const results: Record<string, string> = { SUCCESS: '成功', FAILURE: '失败', DENIED: '拒绝' }
const roles: Record<string, string> = { ADMIN: '管理员', WORKER: '维修工', REPORTER: '报修人' }
const reasons: Record<string, string> = {
  ACCESS_DENIED: '操作者没有查看审计记录的权限。',
  FORBIDDEN: '操作者没有执行这项操作的权限。',
  BAD_CREDENTIALS: '登录凭证未通过校验。',
  ACCOUNT_UNAVAILABLE: '账号当时不可用。',
  SESSION_REVOKE_FAILED: '当时未能撤销登录会话。',
  PASSWORD_POLICY: '新密码未满足安全要求。',
  CONCURRENT_UPDATE: '记录已被其他操作更新。',
  NOT_FOUND: '未找到对应的资源。',
  INVALID_FILTER: '查询或导出的筛选条件未通过校验。',
  WRITE_FAILED: '操作未能写入，请结合追踪编号定位。',
  KB_FORBIDDEN: '操作者没有处理该知识条目的权限。',
  KB_NOT_FOUND: '未找到对应的知识条目。',
  KB_INVALID: '知识条目未通过内容校验。',
  KB_CONFLICT: '知识条目版本已变化。',
  KB_UNSAFE: '知识条目未通过安全校验。',
  KB_IN_USE: '知识条目仍在使用，无法执行该操作。',
  KB_WRITE_FAILED: '知识条目当时未能保存。',
}
const fields: Record<string, string> = {
  status: '状态',
  revision: '修订号',
  version: '版本',
  activeVersion: '已发布版本',
  draftVersion: '草稿版本',
  workerId: '维修工编号',
  assigneeId: '负责人编号',
  maxLoad: '负载上限',
  sortOrder: '排序',
  mustChangePassword: '需修改密码',
  textChanged: '文字已更新',
  rowCount: '记录数',
  rangeDays: '时间范围（天）',
}
const statuses: Record<string, string> = {
  ENABLED: '已启用',
  DISABLED: '已停用',
  DRAFT: '草稿',
  PUBLISHED: '已发布',
  DELETED: '已删除',
}
const routes: Record<string, string> = {
  HOME: '首页',
  LOGIN: '身份验证',
  USER: '报修端',
  WORKER: '维修端',
  ADMIN: '管理端',
  UNKNOWN: '未归类',
}
const errors: Record<string, string> = {
  VUE_ERROR: '页面组件未能正常显示',
  WINDOW_ERROR: '页面脚本执行异常',
  UNHANDLED_REJECTION: '页面操作未能完成',
  SERVER_ERROR: '服务端请求处理异常',
}
const date = new Intl.DateTimeFormat('zh-CN', { year: 'numeric', month: '2-digit', day: '2-digit' })
const minute = new Intl.DateTimeFormat('zh-CN', { hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })
const time = new Intl.DateTimeFormat('zh-CN', {
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
  hourCycle: 'h23',
})

function named(map: Record<string, string>, key: string, fallback: string) {
  return Object.hasOwn(map, key) ? map[key] : fallback
}

function safeCode(key: string) {
  return /^[A-Z][A-Z0-9_]{0,63}$/.test(key) && key !== 'UNKNOWN' ? key : undefined
}

function options(labels: Record<string, string>, all: string, custom = false) {
  return [
    { value: '', label: all },
    ...Object.entries(labels).map(([value, label]) => ({ value, label })),
    ...(custom ? [{ value: 'custom', label: '输入历史代码' }] : []),
  ]
}

export const actionOptions = options(actions, '全部动作', true)
export const resourceOptions = options(resources, '全部资源类型', true)
export const resultOptions = options(results, '全部结果')

export const actionTitle = (key: string) => named(actions, key, '历史操作')
export const actionCode = (key: string) => (Object.hasOwn(actions, key) ? undefined : safeCode(key))
export const resultTitle = (key: string) => named(results, key, '未识别')
export const resultTone = (key: string) =>
  key === 'SUCCESS' ? 'success' : key === 'FAILURE' ? 'danger' : key === 'DENIED' ? 'warning' : 'info'
export const resourceTitle = (key: string) => named(resources, key, '历史资源')
export const resourceCode = (key: string) => (Object.hasOwn(resources, key) ? undefined : safeCode(key))
export const roleTitle = (key: string) => named(roles, key, '未知角色')
export const errorTitle = (entry: DiagnosticEvent) => named(errors, entry.kind, '未归类的错误')
export const routeTitle = (entry: DiagnosticEvent) => named(routes, entry.routeCode, '未归类')
export const reasonTitle = (key: string) => named(reasons, key, '记录了一个受限的原因，请按追踪编号进一步定位。')
export const formatFilterDate = (value: string) => [format(date, value), format(minute, value)].join(' ')
export const formatDatePart = (value: string) => format(date, value)
export const formatTimePart = (value: string) => format(time, value)
export const formatDate = (value: string) => [formatDatePart(value), formatTimePart(value)].join(' ')

function format(formatter: Intl.DateTimeFormat, value: string) {
  const instant = new Date(value)
  return Number.isFinite(instant.getTime()) ? formatter.format(instant) : '—'
}

export function actorTitle(row: AuditRow) {
  if (row.actorKind === 'SYSTEM') return '系统'
  if (row.actorKind === 'ANONYMOUS') return '未登录'
  if (row.actorKind === 'USER' && row.actorId) return row.actorDisplayName || '用户 #' + row.actorId
  return '历史身份未记录'
}

type Value = NonNullable<AuditDetail['before']>[string]

function fieldValue(value: Value | undefined, key: string) {
  if (value == null) return '—'
  if (typeof value === 'boolean') return value ? '是' : '否'
  return key === 'status' && typeof value === 'string' ? named(statuses, value, '未识别') : String(value)
}

export function projectedFields(detail: AuditDetail | undefined) {
  const before = detail?.before ?? {}
  const after = detail?.after ?? {}
  return [...new Set([...Object.keys(before), ...Object.keys(after)])]
    .filter((field) => before[field] != null || after[field] != null)
    .map((field) => ({
      field,
      label: named(fields, field, '登记字段'),
      before: fieldValue(before[field], field),
      after: fieldValue(after[field], field),
      changed: (before[field] ?? null) !== (after[field] ?? null),
    }))
}
