import { setTimeout as sleep } from 'node:timers/promises'
import { deepSeekWeb } from './providers/deepseek-web.mjs'
import { qwenWeb } from './providers/qwen-web.mjs'
import { deepSeekAndroid } from './providers/deepseek-android.mjs'
import { deepSeekIos } from './providers/deepseek-ios.mjs'
import { windowsDesktop } from './providers/windows-desktop.mjs'

// 适配器以服务端 expiresAt 为硬截止，并预留回写时间。诊断只返回标准代码。
const webAdapters = {
  DEEPSEEK: { code: 'DEEPSEEK_WEB', create: deepSeekWeb },
  QWEN: { code: 'QWEN_WEB', create: qwenWeb },
}
const adapters = {
  APP_ANDROID: { code: 'DEEPSEEK_APP_ANDROID', create: deepSeekAndroid },
  APP_IOS: { code: 'DEEPSEEK_APP_IOS', create: deepSeekIos },
  DESKTOP_WINDOWS: { code: 'WINDOWS_UI_AUTOMATION', create: windowsDesktop },
}

async function main() {
  const channel = process.env.GEO_AGENT_CHANNEL || 'WEB'
  const webPlatform = process.env.GEO_AGENT_WEB_PLATFORM || 'DEEPSEEK'
  const registry = channel === 'WEB' ? webAdapters : adapters
  const adapterKey = channel === 'WEB' ? webPlatform : channel
  if (!Object.hasOwn(registry, adapterKey)) throw new Error('采集进程暂未支持该平台或渠道')
  const implementation = registry[adapterKey]
  const adapter = await implementation.create(process.env)
  if (process.argv[2] === '--login') {
    if (!adapter.login) throw new Error('请直接在目标设备上的客户端中完成登录')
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
  capability.set('adapterCode', implementation.code)
  if (adapter.sessionRef) capability.set('sessionRef', adapter.sessionRef)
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

  // 优先处理登录验证，配置了渠道所需的控件后才领取问答任务。
  do {
    try {
      const probe = await request('login-probes/claim?' + capability, 'POST')
      if (probe) {
        const verification = await adapter.verify(probe.sessionRef, probe.expiresAt)
        const result = typeof verification === 'string' ? { outcome: verification } : verification
        await request('login-probes/' + probe.sessionId + '/result', 'PUT', { probeToken: probe.probeToken, ...result })
        console.log('登录验证已记录', probe.sessionId, result.outcome, result.diagnostic ?? '')
      } else if (adapter.canCollect) {
        const task = await request('tasks/claim?' + capability, 'POST')
        if (task) {
          const result = await adapter.collect(task.sessionRef, task.question, task.expiresAt)
          await request('tasks/' + task.taskId + '/result', 'PUT', { ...result, leaseToken: task.leaseToken })
          console.log('采集结果已记录', task.taskId, result.failure ?? 'SUCCEEDED', result.diagnostic ?? '')
        }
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
