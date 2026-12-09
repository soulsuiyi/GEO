import { readFile } from 'node:fs/promises'
import { isAbsolute } from 'node:path'
import { setTimeout as sleep } from 'node:timers/promises'
import { appiumClient } from '../appium/client.mjs'

const LOCATORS = new Set(['id', 'accessibility id', 'xpath', '-android uiautomator'])
const COLLECTION_SELECTORS = ['newChat', 'composer', 'send', 'answer', 'answerReady']

export async function deepSeekAndroid(env) {
  const configPath = env.GEO_ANDROID_PROFILE
  if (!configPath || !isAbsolute(configPath)) throw new Error('请配置 GEO_ANDROID_PROFILE 本机绝对路径')
  const config = JSON.parse(await readFile(configPath, 'utf8'))
  const { sessionRef, udid, appPackage, appActivity, selectors } = config
  if (!/^[A-Za-z0-9_-]{1,100}$/.test(sessionRef ?? '') || !udid || !appPackage || !appActivity
      || !selectors?.signedIn || !selectors?.loginRequired) {
    throw new Error('Android 配置缺少会话、设备、应用或登录控件')
  }
  for (const locator of Object.values(selectors)) {
    if (!LOCATORS.has(locator?.using) || typeof locator.value !== 'string' || !locator.value.trim()) {
      throw new Error('Android 控件定位配置无效')
    }
  }
  const driver = appiumClient(env.GEO_APPIUM_SERVER || 'http://127.0.0.1:4723')
  const capabilities = {
    platformName: 'Android',
    'appium:automationName': 'UiAutomator2',
    'appium:udid': udid,
    'appium:appPackage': appPackage,
    'appium:appActivity': appActivity,
    // 保留设备侧登录和应用数据。管理员从手机端处理登录与验证码。
    'appium:noReset': true,
    'appium:newCommandTimeout': 20,
  }
  if (config.appWaitActivity) capabilities['appium:appWaitActivity'] = config.appWaitActivity

  async function visible(session, selector, parent) {
    if (!selector) return null
    for (const id of await session.find(selector, parent)) {
      try {
        if (await session.displayed(id)) return id
      } catch (error) {
        if (error.protocolCode !== 'stale element reference' && error.protocolCode !== 'no such element') throw error
      }
    }
    return null
  }

  async function loginState(session, until) {
    while (Date.now() < until) {
      if (await visible(session, selectors.loginRequired)) return 'LOGIN_REQUIRED'
      if (await visible(session, selectors.signedIn)) return 'VERIFIED'
      await sleep(300)
    }
    return 'CHECK_FAILED'
  }

  async function duringLease(ref, expiresAt, failed, perform) {
    if (ref !== sessionRef) return failed('SESSION_MISMATCH')
    const leaseEnd = Date.parse(expiresAt ? expiresAt + 'Z' : '')
    if (!Number.isFinite(leaseEnd)) return failed('LEASE_EXPIRED')
    // 留出关闭 Appium 会话和回写结果的时间，过期后停止发设备命令。
    const deadline = leaseEnd - 8_000
    if (deadline <= Date.now()) return failed('LEASE_EXPIRED')
    let session
    try {
      session = await driver.open(capabilities, deadline)
      return await perform(session, deadline)
    } catch (error) {
      if (Date.now() >= deadline) return failed('LEASE_EXPIRED')
      if (!session || error.diagnostic === 'DEVICE_DISCONNECTED') return failed('DEVICE_DISCONNECTED')
      if (error.diagnostic === 'CONTROL_UNSUPPORTED') return failed('CONTROL_UNSUPPORTED')
      return failed('CONTROL_NOT_FOUND')
    } finally {
      await session?.close().catch(() => {})
    }
  }

  async function waitFor(session, selector, until, newConversation = false) {
    while (Date.now() < until) {
      if (await visible(session, selectors.loginRequired)) return null
      const control = await visible(session, selector)
      // 新对话过渡时，旧输入框可能还可见。等历史回答清空再提问。
      if (control && (!newConversation || !(await session.find(selectors.answer)).length)) return control
      await sleep(300)
    }
    throw new Error('未找到 Android 控件')
  }

  return {
    platformCode: 'DEEPSEEK',
    channelCode: 'APP_ANDROID',
    sessionRef,
    canCollect: COLLECTION_SELECTORS.every(key => selectors[key]),

    verify(ref, expiresAt) {
      const failed = diagnostic => ({ outcome: 'CHECK_FAILED', diagnostic })
      return duringLease(ref, expiresAt, failed, async (session, deadline) => {
        const outcome = await loginState(session, Math.min(deadline, Date.now() + 10_000))
        return outcome === 'CHECK_FAILED' ? failed('CONTROL_NOT_FOUND') : { outcome }
      })
    },

    collect(ref, question, expiresAt) {
      const failed = diagnostic => ({ failure: 'TEMPORARY_FAILURE', diagnostic })
      return duringLease(ref, expiresAt, failed, async (session, deadline) => {
        const signIn = await loginState(session, Math.min(deadline, Date.now() + 10_000))
        if (signIn !== 'VERIFIED') return signIn === 'LOGIN_REQUIRED' ? { failure: signIn } : failed('CONTROL_NOT_FOUND')
        const newChat = await waitFor(session, selectors.newChat, Math.min(deadline, Date.now() + 8_000))
        if (!newChat) return { failure: 'LOGIN_REQUIRED' }
        await session.click(newChat)
        const composer = await waitFor(session, selectors.composer, Math.min(deadline, Date.now() + 8_000), true)
        if (!composer) return { failure: 'LOGIN_REQUIRED' }
        await session.clear(composer)
        await session.type(composer, question)
        const send = await waitFor(session, selectors.send, Math.min(deadline, Date.now() + 8_000))
        if (!send) return { failure: 'LOGIN_REQUIRED' }
        await session.click(send)
        return readAnswer(session, Math.min(deadline, Date.now() + 38_000), failed)
      })
    },
  }

  async function readAnswer(session, until, failed) {
    while (Date.now() < until) {
      if (await visible(session, selectors.loginRequired)) return { failure: 'LOGIN_REQUIRED' }
      try {
        const answer = await visible(session, selectors.answer)
        if (answer && await visible(session, selectors.answerReady, answer)) {
          const textNodes = selectors.answerText ? await session.find(selectors.answerText, answer) : [answer]
          const paragraphs = []
          for (const id of textNodes) {
            const text = await session.text(id)
            if (typeof text === 'string' && text.trim()) paragraphs.push(text.trim())
          }
          const text = paragraphs.join('\n')
          if (text && text.length <= 200_000) {
            const png = await session.screenshot(answer).catch(() => null)
            return { answer: text, screenshotPng: supportedScreenshot(png) }
          }
        }
      } catch (error) {
        if (error.protocolCode !== 'stale element reference' && error.protocolCode !== 'no such element') throw error
      }
      await sleep(350)
    }
    return failed('ANSWER_TIMEOUT')
  }
}

function supportedScreenshot(value) {
  if (typeof value !== 'string' || value.length > 1_398_104) return
  const png = Buffer.from(value, 'base64')
  if (png.length < 33 || png.length > 1_048_576 || png.subarray(0, 8).toString('hex') !== '89504e470d0a1a0a') return
  if (png.readUInt32BE(16) > 4096 || png.readUInt32BE(20) > 4096) return
  return png.toString('base64')
}
