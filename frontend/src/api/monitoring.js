import { request } from './request.js'

// 每次切换品牌重新构建路径，耗时较长的执行请求沿用原有超时设置。
export function monitoringApi(brand, config) {
  const base = '/brands/' + brand + '/monitoring'
  const plans = base + '/plans'
  const reports = base + '/reports'
  const execution = { ...config, timeout: 180000 }
  return {
    autoReview: () => request.get(base + '/auto-review', config),
    setAutoReview: enabled => request.put(base + '/auto-review', { enabled }, config),
    reportPage: reports + '/page',
    batches: monitoring => request.get(base + '/api-batches', { ...config, params: { monitoring } }),
    control: (batch, action) => request.post(base + '/api-batches/' + batch + '/' + action, {}, config),
    options: () => Promise.all([
      request.get(base + '/diagnosis-options', config),
      request.get('/brands/' + brand + '/collection-channel-availability', config),
    ]),
    report: id => Promise.all(['', '/results', '/gaps', '/failures']
      .map(suffix => request.get(reports + '/' + id + suffix, config))),
    analysis: id => request.get(reports + '/' + id + '/analysis', config),
    suggest: (id, result) => request.post(reports + '/' + id + '/results/' + result + '/suggestion',
      {}, { ...config, timeout: 30000 }),
    review: (id, result, data) => request.put(reports + '/' + id + '/results/' + result + '/review', data, config),
    addGap: (id, data) => request.post(reports + '/' + id + '/gaps', data, config),
    trends: () => request.get(base + '/trends', config),
    diagnose: data => request.post(base + '/diagnoses', data, execution),
    plans: () => request.get(plans, config),
    createPlan: data => request.post(plans, data, config),
    changeStatus: (id, status) => request.patch(plans + '/' + id + '/status', { status }, config),
    runPlan: id => request.post(plans + '/' + id + '/runs', {}, execution),
  }
}
