import { request } from './request.js'

export function platformApi(config) {
  const base = '/platform/collection'
  const model = base + '/review-model'
  const platforms = base + '/platforms'
  const channels = id => platforms + '/' + id + '/channels'
  const save = (path, id, input) => id
    ? request.put(path + '/' + id, input, config)
    : request.post(path, input, config)
  return {
    reviewModel: () => request.get(model, config),
    saveReviewModel: data => request.put(model, data, config),
    disableReviewModel: () => request.post(model + '/disable', {}, config),
    resetReviewModel: () => request.delete(model, config),
    platforms: () => request.get(platforms, config),
    adapters: () => request.get(base + '/adapters', config),
    savePlatform: (id, data) => save(platforms, id, data),
    saveChannel: (platform, id, data) => save(channels(platform), id, data),
    keyPath: (platform, channel) => channels(platform) + '/' + channel + '/api-key',
    keyStatus: path => request.get(path, config),
    clearKey: path => request.delete(path, config),
    saveKey: (path, key) => request.put(path, { key }, config),
  }
}
