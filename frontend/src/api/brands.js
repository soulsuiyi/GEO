import { request } from './request.js'

export function listBrands(config) {
  return request.get('/brands', config)
}
