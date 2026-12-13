import { request } from './request.js'

// 对照页和真实端详情共用证据地址。截图只按需加载，不在列表中下载。
export function captureApi(brand, config) {
  const root = '/brands/' + brand
  const batches = root + '/device-collection-batches'
  const manual = root + '/manual-captures'
  const result = (batch, id) => batches + '/' + batch + '/results/' + id
  const screenshot = path => request.get(path + '/screenshot', { ...config, responseType: 'blob' })
  return {
    questions: () => request.get(root + '/questions', config),
    manualPage: manual + '/page',
    register: data => request.post(manual, data, config),
    sample: id => request.get(manual + '/' + id, config),
    sampleImage: id => screenshot(manual + '/' + id),
    review: (id, data) => request.put(manual + '/' + id + '/review', data, config),
    batchPage: batches + '/page',
    batches: () => request.get(batches, config),
    batch: id => request.get(batches + '/' + id, config),
    createBatch: data => request.post(batches, data, config),
    result: (batch, id) => request.get(result(batch, id), config),
    image: (batch, id) => screenshot(result(batch, id)),
    compare: (report, webBatchId) => request.get(root + '/monitoring/reports/' + report + '/channel-comparison',
      { ...config, params: { webBatchId } }),
  }
}
