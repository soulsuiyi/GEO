import { setTimeout as sleep } from 'node:timers/promises'
import { deepSeekWeb } from './providers/deepseek-web.mjs'

async function main() {
  const adapter = deepSeekWeb(process.env)
  if (process.argv[2] === '--login') {
    await adapter.login(process.argv[3])
    return
  }

  const deviceId = process.env.GEO_AGENT_DEVICE_ID
  const token = process.env.GEO_AGENT_TOKEN
  const once = process.argv[2] === '--once'
  const server = new URL(process.env.GEO_AGENT_SERVER || 'http://127.0.0.1:8080')
  const local = ['127.0.0.1', 'localhost', '[::1]'].includes(server.hostname)
  if (server.username || server.password || !(server.protocol === 'https:' || (local && server.protocol === 'http:'))) {
    throw new Error('采集进程需要 HTTPS 或本机 HTTP 后端地址')
  }
  if (!/^[1-9][0-9]*$/.test(deviceId ?? '') || !/^[A-Za-z0-9_-]{43}$/.test(token ?? '')) {
    throw new Error('请配置 GEO_AGENT_DEVICE_ID 和 GEO_AGENT_TOKEN')
  }

  const base = new URL('/api/v1/device-agent/' + deviceId + '/', server)
  const capability = new URLSearchParams({ platformCode: adapter.platformCode, channelCode: adapter.channelCode })
  async function request(path, method, data) {
    const response = await fetch(new URL(path, base), {
      method,
      redirect: 'error',
      headers: { 'X-GEO-Device-Token': token, 'Content-Type': 'application/json' },
      body: data === undefined ? undefined : JSON.stringify(data),
      signal: AbortSignal.timeout(5_000),
    })
    if (response.status === 204) return
    if (response.status === 401) {
      const error = new Error('设备凭据失效，请重新签发')
      error.fatal = true
      throw error
    }
    if (!response.ok) throw new Error('设备接口返回 HTTP ' + response.status)
    return response.json()
  }

  // 按平台与渠道声明能力。当前进程只领取会话验证，据此校验真实设备登录状态。
  do {
    try {
      const probe = await request('login-probes/claim?' + capability, 'POST')
      if (probe) {
        const outcome = await adapter.verify(probe.sessionRef)
        await request('login-probes/' + probe.sessionId + '/result', 'PUT', { probeToken: probe.probeToken, outcome })
        console.log('登录验证已记录', probe.sessionId, outcome)
      }
    } catch (error) {
      if (once || error.fatal) throw error
      console.error('设备验证暂未完成，稍后重试。', error.message)
    }
    if (once) return
    await sleep(4_000)
  } while (true)
}

main().catch(error => {
  console.error(error.message)
  process.exitCode = 1
})
