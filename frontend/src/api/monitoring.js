import { request } from './request.js'

export function fetchOptions(brand, config) {
  return Promise.all([
    request.get('/brands/' + brand + '/monitoring/diagnosis-options', config),
    request.get('/brands/' + brand + '/collection-channel-availability', config),
  ])
}

export function fetchReport(brand, report, config) {
  const path = '/brands/' + brand + '/monitoring/reports/' + report
  return Promise.all(['', '/results', '/gaps', '/failures'].map(suffix => request.get(path + suffix, config)))
}
