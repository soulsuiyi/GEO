/** 新接口返回带偏移的时刻，旧版本的无偏移租约按 UTC 兼容。 */
export function parseLeaseTime(expiresAt) {
  if (typeof expiresAt !== 'string' || !expiresAt) return NaN
  return Date.parse(/(?:Z|[+-]\d{2}:\d{2})$/i.test(expiresAt) ? expiresAt : expiresAt + 'Z')
}
