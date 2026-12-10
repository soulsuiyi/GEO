const beijingClock = new Intl.DateTimeFormat('sv-SE', {
  timeZone: 'Asia/Shanghai',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

/** DATETIME 接口已经返回北京时间，页面只调整显示格式。 */
export function formatBeijingTime(value) {
  return value ? value.slice(0, 19).replace('T', ' ') : '—'
}

export function toBeijingInput(value) {
  return value?.slice(0, 16) ?? ''
}

export function beijingNowInput() {
  return beijingClock.format(new Date()).replace(' ', 'T')
}
