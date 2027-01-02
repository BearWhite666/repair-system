import { shallowRef, type App } from 'vue'
import { diagnosticId, makeTraceparent, normalizedShortCode, normalizedTraceId } from './trace'
import { TOKEN_KEY } from '@/api/sessionKey'

type Kind = 'VUE_ERROR' | 'WINDOW_ERROR' | 'UNHANDLED_REJECTION'
type RouteCode = 'HOME' | 'LOGIN' | 'USER' | 'WORKER' | 'ADMIN' | 'UNKNOWN'
type Notice = { id: string; status: 'pending' | 'recorded' | 'local' | 'server' }

const windowMs = 60_000
const burst = 3
const notices = shallowRef<Notice>()
const recognized = new WeakSet<object>()

/** 页面只消费错误编号及是否已送达，不接触异常对象。 */
export const errorNotice = notices

type BusinessErrorNotice = { title: string; detail: string }
const businessNotices = shallowRef<BusinessErrorNotice>()
export const businessErrorNotice = businessNotices

/** 已知业务异常复用错误处理浮层；不伪造追踪号或上报为客户端崩溃。 */
export function showBusinessErrorNotice(title: string, detail: string) {
  const notice = { title, detail }
  businessNotices.value = notice
  return () => {
    if (businessNotices.value === notice) businessNotices.value = undefined
  }
}

export function dismissBusinessErrorNotice() {
  businessNotices.value = undefined
}

/** 根据首段路由生成有限类别，绝不发送完整 URL、查询或编号。 */
export function diagnosticRoute(pathname: string): RouteCode {
  const section = pathname.split('/')[1]
  if (!section) return 'HOME'
  if (section === 'login' || section === 'change-password') return 'LOGIN'
  if (section === 'user') return 'USER'
  if (section === 'worker' || section === 'duty') return 'WORKER'
  if (section === 'admin') return 'ADMIN'
  return 'UNKNOWN'
}

/** 使用对象身份去重；不序列化 Error，不读取 message、stack 或未知属性。 */
export function makeClientErrorReporter(
  send: (kind: Kind, route: RouteCode, id: string) => Promise<string | undefined>,
  publish: (notice: Notice, initial: boolean) => void,
  now = Date.now,
) {
  const seen = new WeakSet<object>()
  let lastOccurrence: { route: RouteCode; at: number } | undefined
  let recent: number[] = []
  let sequence = 0
  return async (kind: Kind, path: string, value: unknown) => {
    if (typeof value === 'object' && value !== null) {
      if (seen.has(value) || recognized.has(value)) return
      seen.add(value)
    }
    const at = now()
    const route = diagnosticRoute(path)
    if (lastOccurrence?.route === route && at - lastOccurrence.at < 1000) return
    lastOccurrence = { route, at }
    const index = ++sequence
    const id = diagnosticId()
    recent = recent.filter((time) => at - time < windowMs)
    if (recent.length >= burst) {
      publish({ id, status: 'local' }, true)
      return
    }
    recent.push(at)
    publish({ id, status: 'pending' }, true)
    try {
      const code = await send(kind, route, id)
      if (index === sequence) publish({ id: code ?? id, status: code ? 'recorded' : 'local' }, false)
    } catch {
      if (index === sequence) publish({ id, status: 'local' }, false)
    }
  }
}

let issued: Notice | undefined
const reportClientError = makeClientErrorReporter(submit, (notice, initial) => {
  // 关闭后不因迟到的回执重新弹出；也不覆盖后来发生的后端错误。
  if (initial || (issued && notices.value === issued)) {
    issued = notice
    notices.value = notice
  }
})

/** 同源最小上报；无 Axios 响应拦截器，故上报失败不会级联或触发注销。 */
async function submit(kind: Kind, routeCode: RouteCode, id: string) {
  const headers = new Headers({ 'Content-Type': 'application/json', traceparent: makeTraceparent(id) })
  try {
    const token = localStorage.getItem(TOKEN_KEY)
    if (token) headers.set('Authorization', 'Bearer ' + token)
  } catch {
    /* 登录前或存储受限时按匿名上报。 */
  }
  const response = await fetch('/api/telemetry/client-errors', {
    method: 'POST',
    mode: 'same-origin',
    credentials: 'omit',
    redirect: 'error',
    headers,
    body: JSON.stringify({ kind, routeCode }),
    signal: AbortSignal.timeout(5000),
  })
  if (response.status !== 202) return
  const body = await response.json()
  return normalizedShortCode(body?.data?.code)
}

/** 捕获客户端异常但不调用 preventDefault，保留原应用的出错处理。 */
export function installClientDiagnostics(app: App) {
  const previous = app.config.errorHandler
  // Vue 有错误处理器后不再默认抛出，保留 Vue 默认处理语义而不导出内容。
  app.config.errorHandler = (value, instance, info) => {
    void reportClientError('VUE_ERROR', location.pathname, value).catch(() => undefined)
    if (previous) previous(value, instance, info)
    else if (import.meta.env.DEV) console.error('Vue 页面发生未处理的异常')
  }
  window.addEventListener('error', (event) => {
    if (event instanceof ErrorEvent) {
      void reportClientError('WINDOW_ERROR', location.pathname, event.error).catch(() => undefined)
    }
  })
  window.addEventListener('unhandledrejection', (event) => {
    void reportClientError('UNHANDLED_REJECTION', location.pathname, event.reason).catch(() => undefined)
  })
}

/** HTTP 请求失败使用服务端已经返回的真实追踪号，不重复提交客户端异常。 */
export function showServerError(error: Error, trace: unknown) {
  recognized.add(error)
  const id = normalizedTraceId(trace)
  if (id) notices.value = { id, status: 'server' }
  else if (typeof globalThis.crypto !== 'undefined') notices.value = { id: diagnosticId(), status: 'local' }
}

/** 关闭当前提示，不改原页面操作或上报结果。 */
export function dismissErrorNotice() {
  notices.value = undefined
}
