export async function requestJson(path, options = {}) {
  let response
  let payload
  const signal = AbortSignal.timeout(15000)
  try {
    response = await fetch(path, { credentials: 'same-origin', ...options, signal })
    payload = await response.json()
  } catch {
    if (signal.aborted) throw new Error('请求超时，请重试。')
    throw new Error('未能获取接口响应，请检查服务连接后重试。')
  }
  if (!response.ok) {
    const error = Object.assign(new Error(payload?.message || `操作失败（HTTP ${response.status}）。`),
      { status: response.status, data: payload })
    if (response.status === 401 && !path.startsWith('/api/auth/')) window.dispatchEvent(new Event('session-expired'))
    throw error
  }
  return payload
}

export function postJson(path, payload) {
  return requestJson(path, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(payload) })
}
