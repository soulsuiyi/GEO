import { request } from './request.js'

export const sessionApi = {
  login: data => request.post('/auth/login', data),
  refresh: () => request.post('/auth/refresh', {}, { headers: { 'X-GEO-Refresh': '1' } }),
  profile: config => request.get('/auth/me', config),
  switchEnterprise: (enterpriseId, config) => request.post('/auth/switch-enterprise', { enterpriseId }, config),
  logout: config => request.post('/auth/logout', {}, config),
}
