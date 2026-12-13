import { request } from './request.js'

export function accountApi(config) {
  const base = '/collection-accounts'
  const devices = '/collection-devices'
  const credential = id => devices + '/' + id + '/agent-credential'
  const account = id => base + '/' + id
  const session = (id, sid) => account(id) + '/sessions/' + sid
  const grant = (id, brand) => account(id) + '/brands/' + brand
  return {
    accounts: () => request.get(base, config),
    account: id => request.get(account(id), config),
    create: data => request.post(base, data, config),
    update: (id, data) => request.patch(account(id), data, config),
    grant: (id, brand) => request.put(grant(id, brand), null, config),
    revoke: (id, brand) => request.delete(grant(id, brand), config),
    bind: (id, data) => request.post(account(id) + '/sessions', data, config),
    unbind: (id, sid) => request.delete(session(id, sid), config),
    sessionAction: (id, sid, action) => request.put(session(id, sid) + '/' + action, null, config),
    probe: (id, sid) => request.post(session(id, sid) + '/login-probe', null, config),
    devices: () => request.get(devices, config),
    register: data => request.post(devices, data, config),
    issueCredential: id => request.post(credential(id), null, config),
    revokeCredential: id => request.delete(credential(id), config),
    channels: () => request.get('/collection-channels', config),
  }
}
