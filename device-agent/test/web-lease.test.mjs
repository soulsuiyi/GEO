import assert from 'node:assert/strict'
import { tmpdir } from 'node:os'
import { test } from 'node:test'
import { deepSeekWeb } from '../src/providers/deepseek-web.mjs'

test('DeepSeek 跳转至短信登录页时识别为需要重新登录', async () => {
  const page = {
    setDefaultTimeout() {},
    async goto() {},
    url: () => 'https://chat.deepseek.com/sign_in',
    locator() { assert.fail('短信登录页无需等待密码输入框或回答控件') },
  }
  const browser = {
    async launchPersistentContext() {
      return { pages: () => [page], async close() {} }
    },
  }
  const adapter = deepSeekWeb({
    GEO_WEB_PROFILE_ROOT: tmpdir(), GEO_WEB_SIGNED_IN_SELECTOR: 'account',
    GEO_WEB_COMPOSER_SELECTOR: 'composer', GEO_WEB_ANSWER_SELECTOR: 'answer', GEO_WEB_ANSWER_READY_SELECTOR: 'ready',
  }, browser)
  const expiresAt = new Date(Date.now() + 30_000).toISOString()

  assert.deepEqual(await adapter.verify('profile', expiresAt), { outcome: 'LOGIN_REQUIRED' })
  assert.deepEqual(await adapter.collect('profile', 'test question', expiresAt), { failure: 'LOGIN_REQUIRED' })
})

test('网页设备租约过期后关闭浏览器，禁止继续发送问题', async () => {
  let opened = 0
  let closed = 0
  let submitted = 0
  let prepare
  const login = { waitFor: async () => { throw new Error('login form hidden') }, isVisible: async () => false }
  const account = { waitFor: async () => {}, isVisible: async () => true }
  const page = {
    setDefaultTimeout: () => {},
    goto: async () => {},
    url: () => 'https://chat.deepseek.com/',
    locator(selector) {
      if (selector === 'account') return { first: () => account }
      if (selector === 'login') return { first: () => login }
      if (selector === 'answer') return { count: async () => 0, nth: () => ({}) }
      assert.equal(selector, 'composer')
      return {
        // 模拟界面迟迟没有完成输入，只有关闭浏览器时才结束。
        fill: () => new Promise((resolve, reject) => { prepare = reject }),
        press: async () => { submitted++ },
      }
    },
  }
  const context = {
    pages: () => [page],
    close: async () => {
      closed++
      prepare?.(new Error('browser closed'))
    },
  }
  const adapter = deepSeekWeb({
    GEO_WEB_PROFILE_ROOT: tmpdir(), GEO_WEB_SIGNED_IN_SELECTOR: 'account', GEO_WEB_LOGIN_SELECTOR: 'login',
    GEO_WEB_COMPOSER_SELECTOR: 'composer', GEO_WEB_ANSWER_SELECTOR: 'answer', GEO_WEB_ANSWER_READY_SELECTOR: 'ready',
  }, {
    launchPersistentContext: async () => {
      opened++
      return context
    },
  })

  assert.deepEqual(await adapter.verify('profile', '2000-01-01T00:00:00'),
    { outcome: 'CHECK_FAILED', diagnostic: 'LEASE_EXPIRED' })
  assert.equal(opened, 0)
  const expiry = new Date(Date.now() + 8_250).toISOString().slice(0, -1)
  assert.deepEqual(await adapter.collect('profile', 'test question', expiry),
    { failure: 'TEMPORARY_FAILURE', diagnostic: 'LEASE_EXPIRED' })
  assert.equal(opened, 1)
  assert.equal(closed, 1)
  assert.equal(typeof prepare, 'function')
  assert.equal(submitted, 0)
})
