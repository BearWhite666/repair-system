/** 只生成非零、固定长度的小写十六进制关联随机数。 */
export function diagnosticId(size = 16) {
  const bytes = crypto.getRandomValues(new Uint8Array(size))
  if (bytes.every((byte) => byte === 0)) bytes[size - 1] = 1
  return Array.from(bytes, (byte) => byte.toString(16).padStart(2, '0')).join('')
}

/** 仅接受 W3C 32 位追踪编号，不接受自由文本。 */
export function normalizedTraceId(value: unknown): string | undefined {
  return typeof value === 'string' && /^(?!0{32}$)[0-9a-f]{32}$/i.test(value) ? value.toLowerCase() : undefined
}

/** 生成一个合法 W3C traceparent，保留同一上报的本地追踪 ID。 */
export function makeTraceparent(traceId = diagnosticId()) {
  return '00-' + traceId + '-' + diagnosticId(8) + '-01'
}

/** Axios 最终只为经过同源验证的业务 API 范围注入诊断头。 */
export function isSameOriginApi(base: string, path: string, origin: string) {
  try {
    // 反斜线和控制字符在浏览器与 Axios 内可能有不同解析方式，直接拒绝。
    if ([...base, ...path].some((char) => char === '\\' || char.charCodeAt(0) <= 32)) return false
    const resolved =
      /^(?:[a-z][a-z0-9+.-]*:)?\/\//i.test(path) || /^[a-z][a-z0-9+.-]*:/i.test(path)
        ? new URL(path, origin)
        : new URL(base.replace(/\/+$/, '') + '/' + path.replace(/^\/+/, ''), origin)
    return resolved.origin === origin && resolved.pathname.startsWith('/api/')
  } catch {
    return false
  }
}

/** 不将服务端自由文本误当做可复制的短码。 */
export function normalizedShortCode(value: unknown): string | undefined {
  if (typeof value !== 'string') return
  const code = value.toUpperCase()
  return /^D-[A-F0-9]{16}$/.test(code) ? code : undefined
}
