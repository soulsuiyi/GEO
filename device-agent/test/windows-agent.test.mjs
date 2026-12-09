import assert from 'node:assert/strict'
import { execFile } from 'node:child_process'
import { mkdtemp, rm, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join, win32 } from 'node:path'
import { test } from 'node:test'
import { fileURLToPath } from 'node:url'
import { promisify } from 'node:util'
import { windowsDesktop } from '../src/providers/windows-desktop.mjs'

test('Windows 适配器按绑定会话和租约调用桌面桥接', async t => {
  const directory = await mkdtemp(join(tmpdir(), 'geo-windows-fixture-'))
  t.after(() => rm(directory, { recursive: true, force: true }))
  const profile = join(directory, 'windows.json')
  const controls = ['signedIn', 'loginRequired', 'newChat', 'composer', 'send', 'answer', 'answerReady']
  await writeFile(profile, JSON.stringify({
    sessionRef: 'windows-qa', platformCode: 'DEEPSEEK',
    executablePath: 'C:/GEO-Tests/Fixture.exe', windowTitle: 'Fixture desktop app',
    selectors: Object.fromEntries(controls.map(name => [name, { automationId: name }])),
  }))

  const calls = []
  let next
  const adapter = await windowsDesktop({ GEO_WINDOWS_PROFILE: profile }, async payload => {
    calls.push(payload)
    if (next instanceof Error) throw next
    return next
  })
  assert.equal(adapter.channelCode, 'DESKTOP_WINDOWS')
  assert.equal(adapter.sessionRef, 'windows-qa')
  assert.equal(adapter.canCollect, true)

  const expiry = new Date(Date.now() + 120_000).toISOString().slice(0, -1)
  assert.deepEqual(await adapter.verify('other', expiry), { outcome: 'CHECK_FAILED', diagnostic: 'SESSION_MISMATCH' })
  assert.deepEqual(await adapter.collect('windows-qa', 'stale', '2000-01-01T00:00:00'),
    { failure: 'TEMPORARY_FAILURE', diagnostic: 'LEASE_EXPIRED' })
  assert.equal(calls.length, 0)

  next = { outcome: 'VERIFIED' }
  assert.deepEqual(await adapter.verify('windows-qa', expiry), { outcome: 'VERIFIED' })
  next = { failure: 'LOGIN_REQUIRED' }
  assert.deepEqual(await adapter.collect('windows-qa', '题目', expiry), { failure: 'LOGIN_REQUIRED' })
  next = new Error('client disconnected')
  assert.deepEqual(await adapter.collect('windows-qa', '题目', expiry),
    { failure: 'TEMPORARY_FAILURE', diagnostic: 'CLIENT_UNAVAILABLE' })
  next = { answer: '同一对话的回答' }
  assert.deepEqual(await adapter.collect('windows-qa', '题目', expiry), { answer: '同一对话的回答' })
  assert.equal(calls[0].mode, 'verify')
  assert.equal(calls[1].mode, 'collect')
  assert.equal(calls[1].question, '题目')
  assert.ok(calls[1].timeoutMs > 0 && calls[1].timeoutMs <= 90_000)
})

test('Windows PowerShell 采集流程用模拟 UIA 控件验证', { skip: process.platform !== 'win32' }, async () => {
  const executable = win32.join(process.env.SystemRoot || 'C:\\Windows',
    'System32', 'WindowsPowerShell', 'v1.0', 'powershell.exe')
  const file = fileURLToPath(new URL('./windows-collection-smoke.ps1', import.meta.url))
  const { stdout } = await promisify(execFile)(executable,
    ['-NoLogo', '-NoProfile', '-NonInteractive', '-File', file], { windowsHide: true, timeout: 15_000 })
  assert.match(stdout, /WINDOWS_COLLECTION_SMOKE_OK/)
})
