import { parseLeaseTime } from '../lease-time.mjs'
import { spawn } from 'node:child_process'
import { readFile } from 'node:fs/promises'
import { isAbsolute, win32 } from 'node:path'
import { fileURLToPath } from 'node:url'

const bridge = fileURLToPath(new URL('../windows/collect.ps1', import.meta.url))
const COLLECTION_SELECTORS = ['newChat', 'composer', 'send', 'answer', 'answerReady']

export async function windowsDesktop(env, runBridge = invokeBridge) {
  const profilePath = env.GEO_WINDOWS_PROFILE
  if (!profilePath || !isAbsolute(profilePath)) throw new Error('请配置 GEO_WINDOWS_PROFILE 本机绝对路径')
  const config = JSON.parse(await readFile(profilePath, 'utf8'))
  const { platformCode, sessionRef, executablePath, windowTitle, selectors } = config

  if (!/^[A-Z0-9_]{1,48}$/.test(platformCode ?? '') || !/^[A-Za-z0-9_-]{1,100}$/.test(sessionRef ?? '')
      || typeof executablePath !== 'string' || !win32.isAbsolute(executablePath)
      || !executablePath.toLowerCase().endsWith('.exe') || typeof windowTitle !== 'string' || !windowTitle.trim()
      || !selectors?.signedIn || !selectors?.loginRequired) {
    throw new Error('Windows 配置缺少平台、会话、客户端路径、窗口标题或登录控件')
  }
  for (const selector of Object.values(selectors)) {
    if (!selector || !['automationId', 'name'].some(key => typeof selector[key] === 'string' && selector[key].trim())) {
      throw new Error('Windows 控件需要配置 AutomationId 或名称')
    }
  }

  async function run(mode, ref, expiresAt, fallback, question) {
    if (ref !== sessionRef) return fallback('SESSION_MISMATCH')
    const leaseEnd = parseLeaseTime(expiresAt)
    const timeLeft = Math.min(90_000, leaseEnd - Date.now() - 8_000)
    if (!(timeLeft > 0)) return fallback('LEASE_EXPIRED')
    try {
      return await runBridge({ mode, config, timeoutMs: timeLeft, question })
    } catch {
      return fallback(Date.now() >= leaseEnd - 8_000 ? 'LEASE_EXPIRED' : 'CLIENT_UNAVAILABLE')
    }
  }

  return {
    platformCode,
    channelCode: 'DESKTOP_WINDOWS',
    sessionRef,
    canCollect: COLLECTION_SELECTORS.every(key => selectors[key]),

    async verify(ref, expiresAt) {
      const result = await run('verify', ref, expiresAt, diagnostic => ({ outcome: 'CHECK_FAILED', diagnostic }))
      return ['VERIFIED', 'LOGIN_REQUIRED'].includes(result?.outcome) ? { outcome: result.outcome }
        : { outcome: 'CHECK_FAILED', diagnostic: result?.diagnostic ?? 'CONTROL_NOT_FOUND' }
    },

    async collect(ref, question, expiresAt) {
      const failed = diagnostic => ({ failure: 'TEMPORARY_FAILURE', diagnostic })
      const result = await run('collect', ref, expiresAt, failed, question)
      if (result?.failure === 'LOGIN_REQUIRED' || result?.failure === 'PERMANENT_FAILURE') {
        return result.diagnostic ? { failure: result.failure, diagnostic: result.diagnostic } : { failure: result.failure }
      }
      if (typeof result?.answer !== 'string' || !result.answer.trim() || result.answer.length > 200_000) {
        return failed(result?.diagnostic ?? 'ANSWER_INVALID')
      }
      return { answer: result.answer }
    },
  }
}

/** 把题目通过标准输入送给本机 UI Automation 脚本，避免放进命令行和系统进程列表。 */
function invokeBridge(payload) {
  if (process.platform !== 'win32') throw new Error('Windows 桌面采集进程需要在 Windows 上运行')
  return new Promise((resolve, reject) => {
    const env = { ...process.env }
    delete env.GEO_AGENT_TOKEN
    const executable = win32.join(env.SystemRoot || 'C:\\Windows', 'System32', 'WindowsPowerShell', 'v1.0', 'powershell.exe')
    const child = spawn(executable, ['-NoLogo', '-NoProfile', '-NonInteractive', '-File', bridge],
      { env, windowsHide: true, stdio: ['pipe', 'pipe', 'ignore'], timeout: payload.timeoutMs })

    let output = ''
    child.stdout.setEncoding('utf8').on('data', data => {
      output += data
      if (output.length > 1_500_000) {
        child.kill()
        reject(new Error('Windows 采集响应过大'))
      }
    })
    child.on('error', reject)
    child.stdin.on('error', reject)
    child.on('close', code => {
      if (code !== 0) {
        reject(new Error('Windows UI Automation 未完成'))
        return
      }
      try {
        resolve(JSON.parse(output))
      } catch (error) {
        reject(error)
      }
    })
    child.stdin.end(JSON.stringify(payload), 'utf8')
  })
}
