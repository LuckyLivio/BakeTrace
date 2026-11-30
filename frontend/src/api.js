export async function requestJson(path, options = {}) {
  let response
  let payload
  const signal = AbortSignal.timeout(15000)
  try {
    response = await fetch(path, { ...options, signal })
    payload = await response.json()
  } catch {
    if (signal.aborted) throw new Error('请求超时，请重试。')
    throw new Error('未能获取接口响应，请检查服务连接后重试。')
  }
  if (!response.ok) {
    throw new Error(payload?.message || `操作失败（HTTP ${response.status}）。`)
  }
  return payload
}
