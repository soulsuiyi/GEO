const beijing = new Intl.DateTimeFormat('sv-SE', {
  timeZone: 'Asia/Shanghai',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
  hourCycle: 'h23',
})

function fromUtc(value) {
  if (value instanceof Date) return value
  // 后端 LocalDateTime 序列化时没有偏移量，但业务时间按 UTC 处理。
  return new Date(/(?:Z|[+-]\d{2}:\d{2})$/i.test(value) ? value : value + 'Z')
}

export function formatBeijingTime(value) {
  if (!value) return '—'
  const date = fromUtc(value)
  return Number.isNaN(date.getTime()) ? '—' : beijing.format(date)
}

export function toBeijingInput(value) {
  const formatted = formatBeijingTime(value)
  return formatted === '—' ? '' : formatted.slice(0, 16).replace(' ', 'T')
}

export function beijingInputToUtc(value) {
  return value ? new Date(value + '+08:00').toISOString() : null
}
