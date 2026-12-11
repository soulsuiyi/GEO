import { parseLeaseTime } from '../lease-time.mjs'
import { resolve, isAbsolute } from 'node:path'
import { chromium } from 'playwright'

const home = 'https://chat.deepseek.com/'

export function deepSeekWeb(env, browser = chromium) {
  const composerSelector = env.GEO_WEB_COMPOSER_SELECTOR
  const answerSelector = env.GEO_WEB_ANSWER_SELECTOR
  const readySelector = env.GEO_WEB_ANSWER_READY_SELECTOR
  const loginSelector = env.GEO_WEB_LOGIN_SELECTOR || 'input[type="password"], input[type="tel"]'

  function profile(sessionRef) {
    const root = env.GEO_WEB_PROFILE_ROOT
    if (!root || !isAbsolute(root) || !/^[A-Za-z0-9_-]{1,100}$/.test(sessionRef ?? '')) {
      throw new Error('请使用本机绝对配置目录和有效的会话标识')
    }
    return resolve(root, 'deepseek', sessionRef)
  }

  function open(sessionRef, headless, timeout = 20_000) {
    // 每个会话持久保存自己的浏览器配置。登录过程由管理员在网页中完成。
    return browser.launchPersistentContext(profile(sessionRef), {
      channel: env.GEO_WEB_BROWSER || 'chrome',
      headless,
      timeout,
    })
  }

  async function chatPage(context, limit) {
    const page = context.pages()[0] ?? await context.newPage()
    page.setDefaultTimeout(limit(5_000))
    await page.goto(home, { waitUntil: 'domcontentloaded', timeout: limit(25_000) })
    return page
  }

  async function loginState(page, limit) {
    const location = new URL(page.url())
    if (location.origin !== new URL(home).origin) return 'CHECK_FAILED'
    // 短信登录页可能没有密码输入框，按站内登录路由识别会话失效。
    if (location.pathname === '/sign_in' || location.pathname === '/sign_in/') return 'LOGIN_REQUIRED'
    const signedIn = env.GEO_WEB_SIGNED_IN_SELECTOR
    if (!signedIn) return 'CHECK_FAILED'
    const login = page.locator(loginSelector).first()
    const account = page.locator(signedIn).first()
    const visible = { state: 'visible', timeout: limit(12_000) }
    // 仅用登录账号专有控件确认会话，避免把访客输入框识别为已登录。
    await Promise.any([account.waitFor(visible), login.waitFor(visible)])
    if (new URL(page.url()).origin !== new URL(home).origin) return 'CHECK_FAILED'
    if (await login.isVisible()) return 'LOGIN_REQUIRED'
    return await account.isVisible() ? 'VERIFIED' : 'CHECK_FAILED'
  }

  /** 网页验证和采集都服从后端租约，提前关闭浏览器给回写留出时间。 */
  async function duringLease(sessionRef, expiresAt, failed, action) {
    const leaseEnd = parseLeaseTime(expiresAt)
    const deadline = leaseEnd - 8_000
    if (!(deadline > Date.now())) return failed('LEASE_EXPIRED')
    let context
    let closing
    let diagnostic = 'CLIENT_UNAVAILABLE'
    const close = () => {
      if (context && !closing) closing = context.close().catch(() => {})
      return closing
    }
    const timer = setTimeout(close, Math.max(0, deadline - Date.now()))
    const limit = max => {
      const milliseconds = Math.min(max, deadline - Date.now())
      if (milliseconds <= 0) throw new Error('lease expired')
      return milliseconds
    }
    try {
      context = await open(sessionRef, true, limit(20_000))
      diagnostic = 'NAVIGATION_FAILED'
      const page = await chatPage(context, limit)
      diagnostic = 'CONTROL_NOT_FOUND'
      const result = await action(page, limit, phase => { diagnostic = phase })
      limit(1)
      return result
    } catch {
      return failed(Date.now() >= deadline ? 'LEASE_EXPIRED' : diagnostic)
    } finally {
      clearTimeout(timer)
      await close()
    }
  }

  return {
    platformCode: 'DEEPSEEK',
    channelCode: 'WEB',
    canCollect: Boolean(env.GEO_WEB_SIGNED_IN_SELECTOR && composerSelector && answerSelector && readySelector),

    async login(sessionRef) {
      const context = await open(sessionRef, false)
      const closed = context.waitForEvent('close')
      try {
        await (context.pages()[0] ?? await context.newPage()).goto(home, {
          waitUntil: 'domcontentloaded',
          timeout: 25_000,
        })
        console.log('请在浏览器内完成登录，完成后关闭窗口。')
        await closed
      } finally {
        await context.close()
      }
    },

    verify(sessionRef, expiresAt) {
      const failed = diagnostic => ({ outcome: 'CHECK_FAILED', diagnostic })
      if (!env.GEO_WEB_SIGNED_IN_SELECTOR) return failed('CONTROL_NOT_FOUND')
      return duringLease(sessionRef, expiresAt, failed, async (page, limit) => {
        const outcome = await loginState(page, limit)
        return outcome === 'CHECK_FAILED' ? failed('CONTROL_NOT_FOUND') : { outcome }
      })
    },

    collect(sessionRef, question, expiresAt) {
      const failed = diagnostic => ({ failure: 'TEMPORARY_FAILURE', diagnostic })
      return duringLease(sessionRef, expiresAt, failed, async (page, limit, stage) => {
        const state = await loginState(page, limit)
        if (state !== 'VERIFIED') return state === 'LOGIN_REQUIRED' ? { failure: state } : failed('CONTROL_NOT_FOUND')

        const answers = page.locator(answerSelector)
        // 捕获本轮新增的回答，完成标记必须属于这条回答。
        const nextAnswer = answers.nth(await answers.count())
        const composer = page.locator(composerSelector)
        await composer.fill(question, { timeout: limit(5_000) })
        if (env.GEO_WEB_SEND_SELECTOR) {
          await page.locator(env.GEO_WEB_SEND_SELECTOR).click({ timeout: limit(5_000) })
        } else {
          await composer.press('Enter', { timeout: limit(5_000) })
        }
        const login = page.locator(loginSelector).first()
        const ready = nextAnswer.locator(readySelector).first()
        stage('ANSWER_TIMEOUT')
        const visible = { state: 'visible', timeout: limit(38_000) }
        await Promise.any([ready.waitFor(visible), login.waitFor(visible)])
        if (await login.isVisible()) return { failure: 'LOGIN_REQUIRED' }
        if (new URL(page.url()).origin !== new URL(home).origin || !await ready.isVisible()) {
          return failed('ANSWER_TIMEOUT')
        }

        const answerBody = env.GEO_WEB_ANSWER_TEXT_SELECTOR
          ? nextAnswer.locator(env.GEO_WEB_ANSWER_TEXT_SELECTOR).first() : nextAnswer
        stage('ANSWER_INVALID')
        const answer = (await answerBody.innerText({ timeout: limit(3_000) })).trim()
        if (!answer || answer.length > 200_000) return failed('ANSWER_INVALID')
        const citations = await answerBody.locator('a[href]').evaluateAll(links => {
          const unique = new Map()
          for (const link of links) {
            if (!URL.canParse(link.href)) continue
            const url = new URL(link.href)
            // 浏览器允许片段中继续出现 #，回写接口使用 URI 校验，需要转义片段内的分隔符。
            const fragment = url.hash.slice(1)
            if (fragment.includes('#')) url.hash = fragment.replaceAll('#', '%23')
            if ((url.protocol === 'http:' || url.protocol === 'https:') && !url.username && !url.password
              && url.href.length <= 2048 && link.getClientRects().length > 0 && !unique.has(url.href)) {
              unique.set(url.href, { url: url.href, snippet: link.innerText.trim().slice(0, 2000) })
            }
            if (unique.size === 30) break
          }
          return [...unique.values()]
        })
        // 仅截取回答正文，避开账户控件、历史对话和提示框。
        const bounds = await answerBody.boundingBox({ timeout: limit(2_000) }).catch(() => null)
        const screenshot = bounds && bounds.width <= 4096 && bounds.height <= 4096
          ? await answerBody.screenshot({ type: 'png', scale: 'css', timeout: limit(3_000) }).catch(() => null) : null
        return {
          answer,
          citations,
          screenshotPng: screenshot && screenshot.length <= 1_048_576 ? screenshot.toString('base64') : undefined,
        }
      })
    },
  }
}
