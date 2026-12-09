import { resolve, isAbsolute } from 'node:path'
import { chromium } from 'playwright'

const home = 'https://chat.deepseek.com/'

export function deepSeekWeb(env) {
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

  return {
    platformCode: 'DEEPSEEK',
    channelCode: 'WEB',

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
        const signedIn = env.GEO_WEB_SIGNED_IN_SELECTOR
        if (!signedIn) return 'CHECK_FAILED'
        context = await open(sessionRef, true)
        const page = context.pages()[0] ?? await context.newPage()
        await page.goto(home, { waitUntil: 'domcontentloaded', timeout: 25_000 })
        const login = page.locator(env.GEO_WEB_LOGIN_SELECTOR || 'input[type="password"]').first()
        const account = page.locator(signedIn).first()
        // 只用已登录账号专有控件确认会话，访客也可见的输入框不作为验证依据。
        const visible = { state: 'visible', timeout: 12_000 }
        await Promise.any([account.waitFor(visible), login.waitFor(visible)])
        if (new URL(page.url()).origin !== new URL(home).origin) return 'CHECK_FAILED'
        if (await login.isVisible()) return 'LOGIN_REQUIRED'
        return await account.isVisible() ? 'VERIFIED' : 'CHECK_FAILED'
      } catch {
        return 'CHECK_FAILED'
      } finally {
        await context?.close().catch(() => {})
      }
    },
  }
}
