const ELEMENT = 'element-6066-11e4-a52e-4f735466cecf'

/** 本机 Appium WebDriver 会话，仅暴露采集需要的控件操作。 */
export function appiumClient(address) {
  const base = new URL(address)
  if (!['http:', 'https:'].includes(base.protocol)
    || !['127.0.0.1', 'localhost', '[::1]'].includes(base.hostname)
    || base.username || base.password || base.search || base.hash) {
    throw new Error('Appium 必须使用本机 HTTP 或 HTTPS 地址')
  }
  if (!base.pathname.endsWith('/')) base.pathname += '/'

  async function command(path, method, payload, timeout) {
    let response
    try {
      response = await fetch(new URL(path, base), {
        method,
        redirect: 'error',
        headers: { 'Content-Type': 'application/json' },
        body: payload === undefined ? undefined : JSON.stringify(payload),
        signal: AbortSignal.timeout(timeout),
      })
    } catch {
      const error = new Error('Appium 本机连接中断或超时')
      error.diagnostic = 'DEVICE_DISCONNECTED'
      throw error
    }
    if (response.status === 204) return null
    const { value } = await response.json()
    if (!response.ok || value?.error) {
      const error = new Error('Appium 命令失败')
      error.protocolCode = value?.error
      if (['invalid session id', 'session not created'].includes(error.protocolCode)) {
        error.diagnostic = 'DEVICE_DISCONNECTED'
      }
      if (['unsupported operation', 'unknown command'].includes(error.protocolCode)) {
        error.diagnostic = 'CONTROL_UNSUPPORTED'
      }
      throw error
    }
    return value
  }

  return {
    async open(capabilities, deadline) {
      const remaining = limit => {
        const ms = Math.min(limit, deadline - Date.now())
        if (ms <= 0) throw new Error('采集执行时限已到')
        return ms
      }
      const session = await command('session', 'POST', { capabilities: { alwaysMatch: capabilities, firstMatch: [{}] } },
        remaining(40_000))
      if (!session?.sessionId) throw new Error('Appium 没有返回会话标识')
      const path = 'session/' + encodeURIComponent(session.sessionId)
      const element = id => '/element/' + encodeURIComponent(id)
      const run = (route, method = 'GET', payload) => command(path + route, method, payload, remaining(5_000))

      return {
        async find(selector, parent) {
          const value = await run((parent ? element(parent) : '') + '/elements', 'POST', selector)
          return Array.isArray(value) ? value.map(item => item[ELEMENT]).filter(id => typeof id === 'string') : []
        },
        displayed: id => run(element(id) + '/displayed'),
        click: id => run(element(id) + '/click', 'POST', {}),
        clear: id => run(element(id) + '/clear', 'POST', {}),
        type: (id, text) => run(element(id) + '/value', 'POST', { text }),
        text: id => run(element(id) + '/text'),
        screenshot: id => run(element(id) + '/screenshot'),
        close: () => command(path, 'DELETE', undefined, 4_000),
      }
    },
  }
}
