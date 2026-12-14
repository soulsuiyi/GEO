import test from 'node:test'
import assert from 'node:assert/strict'
import { monitoringApi } from '../src/api/monitoring.js'
import { captureApi } from '../src/api/capture.js'
import { contentApi } from '../src/api/content.js'
import { platformApi } from '../src/api/platform.js'
import { accountApi } from '../src/api/account.js'
import { navigationFor } from '../src/router/navigation.js'

// 在 Axios 适配器处截获请求，回归接口路径和请求体，不访问后台。
const config = { adapter: async ({ url, method, data, timeout, responseType }) => ({
  status: 200, data: { url, method, data, timeout, responseType },
}) }

test('平台和企业的导航范围独立', () => {
  const ids = role => navigationFor(role).map(item => item.id)
  assert.deepEqual(ids('PLATFORM_ADMIN'), ['enterprises', 'platform-config'])
  assert.ok(ids('ENTERPRISE_ADMIN').includes('members'))
  assert.ok(!ids('VIEWER').includes('collection-accounts'))
})

test('诊断、报告与历史证据沿用选中的品牌和平台', async () => {
  const input = { platformIds: [2], questionLimit: 1, webBatchId: null }
  const { data } = await monitoringApi(3, config).diagnose(input)
  assert.equal(data.url, '/brands/3/monitoring/diagnoses')
  assert.equal(data.timeout, 180000)
  assert.deepEqual(JSON.parse(data.data), input)
  const rows = await monitoringApi(4, config).report(15)
  assert.deepEqual(rows.map(row => row.data.url), ['', '/results', '/gaps', '/failures']
    .map(suffix => '/brands/4/monitoring/reports/15' + suffix))
  const image = await captureApi(4, config).image(5, 18)
  assert.equal(image.data.url, '/brands/4/device-collection-batches/5/results/18/screenshot')
  assert.equal(image.data.responseType, 'blob')
})

test('知识审核与问题更新使用不同资源', async () => {
  const fact = await contentApi(1, true, config).review({ id: 3, revisionId: 7 }, { decision: 'APPROVED' })
  assert.equal(fact.data.url, '/brands/1/knowledge/3/revisions/7/review')
  const question = await contentApi(2, false, config).updateQuestion(9, {})
  assert.equal(question.data.url, '/brands/2/questions/9')
  assert.equal(question.data.method, 'put')
})

test('区分渠道密钥、账号授权与终端会话', async () => {
  const platform = platformApi(config)
  const key = await platform.keyStatus(platform.keyPath(3, 6))
  assert.equal(key.data.url, '/platform/collection/platforms/3/channels/6/api-key')
  const account = accountApi(config)
  const revoke = await account.revoke(2, 4)
  assert.equal(revoke.data.method, 'delete')
  assert.equal(revoke.data.url, '/collection-accounts/2/brands/4')
  assert.equal((await account.probe(2, 7)).data.url, '/collection-accounts/2/sessions/7/login-probe')
})

test('异步 API 进度和控制均绑定当前品牌与批次', async () => {
  const api = monitoringApi(18, config)
  assert.equal((await api.batches(true)).data.url, '/brands/18/monitoring/api-batches')
  for (const action of ['PAUSE','RESUME','CANCEL']) {
    const { data } = await api.control(46, action)
    assert.equal(data.method, 'post')
    assert.equal(data.url, '/brands/18/monitoring/api-batches/46/' + action)
  }
})

test('真实报告分析与核验限定品牌、报告和回答', async () => {
  const api = monitoringApi(8, config)
  const url = '/brands/8/monitoring/reports/36'
  assert.equal((await api.analysis(36)).data.url, url + '/analysis')
  const { data } = await api.review(36, 22, { mentioned: false, recommended: false, facts: {}, citations: {} })
  assert.equal(data.method, 'put')
  assert.equal(data.url, url + '/results/22/review')
})

test('模型建议走独立接口，不提交人工核验', async () => {
  const { data } = await monitoringApi(3, config).suggest(7, 9)
  assert.equal(data.url, '/brands/3/monitoring/reports/7/results/9/suggestion')
  assert.equal(data.method, 'post')
})

test('平台核验模型使用独立资源和停用操作', async () => {
  const api = platformApi(config)
  const path = '/platform/collection/review-model'
  assert.equal((await api.reviewModel()).data.url, path)
  assert.equal((await api.saveReviewModel({})).data.method, 'put')
  assert.equal((await api.disableReviewModel()).data.url, path + '/disable')
  assert.equal((await api.resetReviewModel()).data.method, 'delete')
})

test('自动分析授权仅针对当前品牌', async () => {
  const api = monitoringApi(17, config)
  const path = '/brands/17/monitoring/auto-review'
  assert.equal((await api.autoReview()).data.url, path)
  const { data } = await api.setAutoReview(true)
  assert.equal(data.url, path)
  assert.equal(data.method, 'put')
})
