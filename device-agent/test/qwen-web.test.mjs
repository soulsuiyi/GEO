import assert from 'node:assert/strict'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { test } from 'node:test'
import { deepSeekWeb } from '../src/providers/deepseek-web.mjs'
import { qwenWeb } from '../src/providers/qwen-web.mjs'

test('网页适配器使用独立的平台会话目录与登录页', async () => {
  const visits = []
  const profiles = []
  const env = { GEO_WEB_PROFILE_ROOT: tmpdir(), GEO_WEB_SIGNED_IN_SELECTOR: '[data-account]' }
  function browser(loginPage) {
    return {
      async launchPersistentContext(directory) {
        profiles.push(directory)
        return {
          pages: () => [{
            setDefaultTimeout() {},
            async goto(url) { visits.push(url) },
            url: () => loginPage,
            locator() { assert.fail('应直接识别站内登录路由') },
          }],
          async close() {},
        }
      },
    }
  }
  const deepseek = deepSeekWeb(env, browser('https://chat.deepseek.com/sign_in'))
  const qwen = qwenWeb(env, browser('https://www.qianwen.com/login'))
  const expiry = new Date(Date.now() + 30_000).toISOString()
  assert.equal(deepseek.platformCode, 'DEEPSEEK')
  assert.equal(qwen.platformCode, 'QWEN')
  assert.deepEqual(await deepseek.verify('same-ref', expiry), { outcome: 'LOGIN_REQUIRED' })
  assert.deepEqual(await qwen.verify('same-ref', expiry), { outcome: 'LOGIN_REQUIRED' })
  assert.deepEqual(visits, ['https://chat.deepseek.com/', 'https://www.qianwen.com/'])
  assert.deepEqual(profiles, [join(tmpdir(), 'deepseek', 'same-ref'), join(tmpdir(), 'qwen', 'same-ref')])
})

test('千问访客输入框可用于设备验证，DeepSeek 仍要求登录控件配置', async () => {
  const env = { GEO_WEB_PROFILE_ROOT: tmpdir() }
  const browser = {
    async launchPersistentContext() {
      return {
        pages: () => [{
          setDefaultTimeout() {},
          async goto() {},
          url: () => 'https://www.qianwen.com/',
          locator(selector) {
            const composer = selector.includes('向千问提问')
            return { first: () => ({
              async waitFor() { if (!composer) throw new Error('登录框未显示') },
              async isVisible() { return composer },
            }) }
          },
        }],
        async close() {},
      }
    },
  }
  const qwen = qwenWeb(env, browser)
  const deepseek = deepSeekWeb(env, browser)
  const expiry = new Date(Date.now() + 30_000).toISOString()
  assert.equal(qwen.canCollect, true)
  assert.deepEqual(await qwen.verify('guest', expiry), { outcome: 'VERIFIED' })
  assert.equal(deepseek.canCollect, false)
  assert.deepEqual(await deepseek.verify('guest', expiry), { outcome: 'CHECK_FAILED', diagnostic: 'CONTROL_NOT_FOUND' })
})
