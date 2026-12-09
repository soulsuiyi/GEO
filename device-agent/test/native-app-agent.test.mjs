import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { once } from 'node:events'
import { mkdtemp, rm, writeFile } from 'node:fs/promises'
import { createServer } from 'node:http'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { test } from 'node:test'

const element = 'element-6066-11e4-a52e-4f735466cecf'
const png = 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/J1sAAAAASUVORK5CYII='
const token = 'A'.repeat(43)
const ids = ['signedIn', 'loginRequired', 'newChat', 'composer', 'send', 'answer', 'answerReady', 'answerText']
const selectors = Object.fromEntries(ids.map(id => [id, { using: 'accessibility id', value: id }]))

const targets = [
  { name: 'Android', channel: 'APP_ANDROID', profileKey: 'GEO_ANDROID_PROFILE',
    driver: 'UiAutomator2', app: { appPackage: 'org.example.app', appActivity: '.Main' } },
  { name: 'iOS', channel: 'APP_IOS', profileKey: 'GEO_IOS_PROFILE',
    driver: 'XCUITest', app: { bundleId: 'org.example.app', updatedWDABundleId: 'org.example.wda', usePreinstalledWDA: true } },
]

for (const target of targets) {
  test(target.name + ' 按会话领取并处理登录、回答和掉线恢复', t => verifyAgent(t, target))
}

async function verifyAgent(t, target) {
  const directory = await mkdtemp(join(tmpdir(), 'geo-android-fixture-'))
  const profile = join(directory, 'device.json')
  await writeFile(profile, JSON.stringify({
    sessionRef: 'device-test', udid: 'fixture-serial', ...target.app, selectors,
  }))
  t.after(() => rm(directory, { recursive: true, force: true }))

  let scenario, sent, typed, opened, closed, lookups, result
  const exceptions = []
  const server = createServer(async (req, res) => {
    function json(status, body) {
      res.writeHead(status, { 'Content-Type': 'application/json' })
      res.end(body === undefined ? undefined : JSON.stringify(body))
    }
    try {
      const url = new URL(req.url, 'http://127.0.0.1')
      let raw = ''
      for await (const chunk of req) raw += chunk
      const payload = raw ? JSON.parse(raw) : {}
      if (url.pathname.startsWith('/api/v1/device-agent/')) {
        assert.equal(req.headers['x-geo-device-token'], token)
        if (req.method === 'POST') {
          assert.equal(url.searchParams.get('channelCode'), target.channel)
          assert.equal(url.searchParams.get('platformCode'), 'DEEPSEEK')
          assert.equal(url.searchParams.get('sessionRef'), 'device-test')
          const expiresAt = new Date(Date.now() + (scenario === 'expired' ? 1_000 : 120_000)).toISOString().slice(0, -1)
          if (url.pathname.endsWith('/login-probes/claim')) {
            return scenario === 'probe' ? json(200, { sessionId: 2, probeToken: 'probe', sessionRef: 'device-test', expiresAt }) : json(204)
          }
          return json(200, { taskId: 3, leaseToken: 'lease', sessionRef: scenario === 'wrong-session' ? 'other' : 'device-test',
            question: '移动端采集问题？', expiresAt })
        }
        result = payload
        return json(204)
      }

      if (url.pathname === '/wd/hub/session') {
        opened++
        const caps = payload.capabilities.alwaysMatch
        assert.equal(caps.platformName, target.name)
        assert.equal(caps['appium:automationName'], target.driver)
        for (const [key, value] of Object.entries(target.app)) assert.equal(caps['appium:' + key], value)
        assert.equal(caps['appium:useNewWDA'], target.name === 'iOS' ? false : undefined)
        assert.equal(caps['appium:noReset'], true)
        assert.equal(caps['appium:udid'], 'fixture-serial')
        assert.equal(req.headers['x-geo-device-token'], undefined)
        if (scenario === 'disconnected') {
          return json(500, { value: { error: 'session not created' } })
        }
        return json(200, { value: { sessionId: 'mock-session' } })
      }

      const path = url.pathname.replace('/wd/hub/session/mock-session', '')
      if (req.method === 'DELETE' && !path) {
        closed++
        return json(200, { value: null })
      }
      if (path.endsWith('/elements')) {
        const id = payload.value
        if (id === 'loginRequired' || id === 'signedIn') {
          return json(200, { value: ((id === 'loginRequired') === (scenario === 'login')) ? [{ [element]: id }] : [] })
        }
        if (id === 'answer') {
          lookups++
          return json(200, { value: sent && lookups >= 3 ? [{ [element]: 'answer' }] : [] })
        }
        if (id === 'answerText') {
          assert.equal(path, '/element/answer/elements')
          return json(200, { value: [{ [element]: 'paragraph1' }, { [element]: 'paragraph2' }] })
        }
        if (id === 'answerReady') assert.equal(path, '/element/answer/elements')
        return json(200, { value: [{ [element]: id }] })
      }
      const match = /^\/element\/([^/]+)\/([^/]+)$/.exec(path)
      assert.ok(match, path)
      const [, id, action] = match
      if (action === 'value') typed = payload.text
      if (action === 'click' && id === 'send') sent = true
      if (action === 'displayed') return json(200, { value: true })
      if (action === 'text') return json(200, { value: id === 'paragraph1' ? '第一段' : '第二段' })
      if (action === 'screenshot') return json(200, { value: png })
      return json(200, { value: null })
    } catch (error) {
      exceptions.push(error)
      json(500, { value: { error: 'fixture failure' } })
    }
  })
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  t.after(() => server.close())

  const address = 'http://127.0.0.1:' + server.address().port
  async function run(mode) {
    scenario = mode
    sent = false
    typed = ''
    opened = closed = lookups = 0
    result = undefined
    const child = spawn(process.execPath, ['src/agent.mjs', '--once'], {
      env: { ...process.env, GEO_AGENT_CHANNEL: target.channel, [target.profileKey]: profile,
        GEO_APPIUM_SERVER: address + '/wd/hub', GEO_AGENT_SERVER: address, GEO_AGENT_DEVICE_ID: '1',
        GEO_AGENT_TOKEN: token },
      stdio: 'pipe',
    })
    let stderr = ''
    child.stderr.setEncoding('utf8').on('data', data => { stderr += data })
    const [code] = await once(child, 'close')
    assert.deepEqual(exceptions, [])
    assert.equal(code, 0, stderr)
    return result
  }

  assert.deepEqual(await run('probe'), { probeToken: 'probe', outcome: 'VERIFIED' })
  assert.equal(closed, 1)
  assert.deepEqual(await run('login'), { leaseToken: 'lease', failure: 'LOGIN_REQUIRED' })
  assert.equal(sent, false)
  assert.deepEqual(await run('disconnected'),
    { leaseToken: 'lease', failure: 'TEMPORARY_FAILURE', diagnostic: 'DEVICE_DISCONNECTED' })
  assert.deepEqual(await run('wrong-session'),
    { leaseToken: 'lease', failure: 'TEMPORARY_FAILURE', diagnostic: 'SESSION_MISMATCH' })
  assert.equal(opened, 0)
  assert.deepEqual(await run('expired'),
    { leaseToken: 'lease', failure: 'TEMPORARY_FAILURE', diagnostic: 'LEASE_EXPIRED' })
  assert.equal(opened, 0)
  assert.deepEqual(await run('recovered'), { leaseToken: 'lease', answer: '第一段\n第二段', screenshotPng: png })
  assert.equal(typed, '移动端采集问题？')
  assert.equal(closed, 1)
}
