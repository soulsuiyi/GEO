import { request } from './request.js'

export function contentApi(brand, knowledge, config) {
  const root = '/brands/' + brand
  const module = knowledge ? 'knowledge' : 'questions'
  const base = root + '/' + module
  const sheet = root + '/spreadsheets/' + module
  const revisions = id => base + '/' + id + '/revisions'
  const revision = row => revisions(row.id) + '/' + row.revisionId
  return {
    page: base + '/page',
    create: data => request.post(base, data, config),
    revise: (id, data) => request.post(revisions(id), data, config),
    submit: (row, data) => request.post(revision(row) + '/submit', data, config),
    revisions: id => request.get(revisions(id), config),
    reviews: id => request.get(base + '/' + id + '/reviews', config),
    review: (row, data) => request.post(revision(row) + '/review', data, config),
    overview: () => request.get(root + '/knowledge/overview', config),
    facts: id => request.get(base + '/' + id + '/facts', config),
    updateQuestion: (id, data) => request.put(base + '/' + id, data, config),
    changeStatus: (id, status) => request.patch(base + '/' + id + '/status', { status }, config),
    candidates: () => request.post(base + '/candidates', {}, config),
    download: () => request.get(sheet, { ...config, responseType: 'blob' }),
    upload: data => request.post(sheet, data, config),
  }
}
