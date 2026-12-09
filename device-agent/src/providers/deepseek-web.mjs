import { resolve, isAbsolute } from 'node:path'
import { chromium } from 'playwright'

const home = 'https://chat.deepseek.com/'

export function deepSeekWeb(env) {
  const composerSelector = env.GEO_WEB_COMPOSER_SELECTOR
  const answerSelector = env.GEO_WEB_ANSWER_SELECTOR
  const readySelector = env.GEO_WEB_ANSWER_READY_SELECTOR
  const loginSelector = env.GEO_WEB_LOGIN_SELECTOR || 'input[type="password"]'

  function profile(sessionRef) {
    const root = env.GEO_WEB_PROFILE_ROOT
    if (!root || !isAbsolute(root) || !/^[A-Za-z0-9_-]{1,100}$/.test(sessionRef ?? '')) {
      throw new Error('请使用本机绝对配置目录和有效的会话标识')
    }
    return resolve(root, 'deepseek', sessionRef)
  }

  function open(sessionRef, headless) {
    // 每个会话持久保存自己的浏览器配置。登录过程由管理员在网页中完成。
    return chromium.launchPersistentContext(profile(sessionRef), {
      channel: env.GEO_WEB_BROWSER || 'chrome',
      headless,
      timeout: 20_000,
    })
  }

  async function chatPage(context) {
    const page = context.pages()[0] ?? await context.newPage()
    page.setDefaultTimeout(5_000)
    await page.goto(home, { waitUntil: 'domcontentloaded', timeout: 25_000 })
    return page
  }

  async function loginState(page) {
    const signedIn = env.GEO_WEB_SIGNED_IN_SELECTOR
    if (!signedIn) return 'CHECK_FAILED'
    const login = page.locator(loginSelector).first()
    const account = page.locator(signedIn).first()
    const visible = { state: 'visible', timeout: 12_000 }
    // 仅用登录账号专有控件确认会话，避免把访客输入框识别为已登录。
    await Promise.any([account.waitFor(visible), login.waitFor(visible)])
    if (new URL(page.url()).origin !== new URL(home).origin) return 'CHECK_FAILED'
    if (await login.isVisible()) return 'LOGIN_REQUIRED'
    return await account.isVisible() ? 'VERIFIED' : 'CHECK_FAILED'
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

    async verify(sessionRef) {
      let context
      try {
        if (!env.GEO_WEB_SIGNED_IN_SELECTOR) return 'CHECK_FAILED'
        context = await open(sessionRef, true)
        return await loginState(await chatPage(context))
      } catch {
        return 'CHECK_FAILED'
      } finally {
        await context?.close().catch(() => {})
      }
    },

    async collect(sessionRef, question) {
      let context
      try {
        context = await open(sessionRef, true)
        const page = await chatPage(context)
        const state = await loginState(page)
        if (state !== 'VERIFIED') return { failure: state === 'LOGIN_REQUIRED' ? state : 'TEMPORARY_FAILURE' }

        const answers = page.locator(answerSelector)
        // 捕获本轮新增的回答，完成标记必须属于这条回答。
        const nextAnswer = answers.nth(await answers.count())
        const composer = page.locator(composerSelector)
        await composer.fill(question)
        if (env.GEO_WEB_SEND_SELECTOR) {
          await page.locator(env.GEO_WEB_SEND_SELECTOR).click()
        } else {
          await composer.press('Enter')
        }
        const login = page.locator(loginSelector).first()
        const ready = nextAnswer.locator(readySelector).first()
        const visible = { state: 'visible', timeout: 38_000 }
        await Promise.any([ready.waitFor(visible), login.waitFor(visible)])
        if (await login.isVisible()) return { failure: 'LOGIN_REQUIRED' }
        if (new URL(page.url()).origin !== new URL(home).origin || !await ready.isVisible()) {
          return { failure: 'TEMPORARY_FAILURE' }
        }

        const answerBody = env.GEO_WEB_ANSWER_TEXT_SELECTOR
          ? nextAnswer.locator(env.GEO_WEB_ANSWER_TEXT_SELECTOR).first() : nextAnswer
        const answer = (await answerBody.innerText({ timeout: 3_000 })).trim()
        if (!answer || answer.length > 200_000) return { failure: 'TEMPORARY_FAILURE' }
        const citations = await answerBody.locator('a[href]').evaluateAll(links => {
          const unique = new Map()
          for (const link of links) {
            if (!URL.canParse(link.href)) continue
            const url = new URL(link.href)
            if ((url.protocol === 'http:' || url.protocol === 'https:') && !url.username && !url.password
              && url.href.length <= 2048 && link.getClientRects().length > 0 && !unique.has(url.href)) {
              unique.set(url.href, { url: url.href, snippet: link.innerText.trim().slice(0, 2000) })
            }
            if (unique.size === 30) break
          }
          return [...unique.values()]
        })
        // 仅截取回答正文，避开账户控件、历史对话和提示框。
        const bounds = await answerBody.boundingBox({ timeout: 2_000 })
        const screenshot = bounds && bounds.width <= 4096 && bounds.height <= 4096
          ? await answerBody.screenshot({ type: 'png', scale: 'css', timeout: 3_000 }).catch(() => null) : null
        return {
          answer,
          citations,
          screenshotPng: screenshot && screenshot.length <= 1_048_576 ? screenshot.toString('base64') : undefined,
        }
      } catch {
        return { failure: 'TEMPORARY_FAILURE' }
      } finally {
        await context?.close().catch(() => {})
      }
    },
  }
}
