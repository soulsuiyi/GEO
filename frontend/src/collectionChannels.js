const labels = {
  WEB: '网页端',
  APP_ANDROID: 'Android App',
  APP_IOS: 'iOS App',
  DESKTOP_WINDOWS: 'Windows 客户端',
}

export const channelLabel = code => labels[code] ?? code

export function groupChannelsByPlatform(channels) {
  const platforms = new Map()
  const order = Object.keys(labels)
  const channelOrder = code => order.includes(code) ? order.indexOf(code) : order.length

  for (const channel of channels) {
    if (!platforms.has(channel.platformCode)) {
      platforms.set(channel.platformCode, { code: channel.platformCode, name: channel.platformName, channels: [] })
    }
    platforms.get(channel.platformCode).channels.push(channel)
  }
  for (const platform of platforms.values()) {
    platform.channels.sort((a, b) => channelOrder(a.channelCode) - channelOrder(b.channelCode))
  }
  return [...platforms.values()]
}

export const isChannelReady = channel => ['VERIFIED', 'MANUAL_CONFIRMED'].includes(channel.status)

export function channelStatusLabel(channel) {
  if (channel.status === 'VERIFIED') return '设备会话已验证'
  if (channel.status === 'MANUAL_CONFIRMED') return '会话已人工确认'
  return '缺少可用的已授权设备会话'
}

const diagnostics = {
  LEASE_EXPIRED: '执行时限已到',
  SESSION_MISMATCH: '设备绑定会话不匹配',
  CLIENT_UNAVAILABLE: '浏览器或客户端不可用',
  NAVIGATION_FAILED: '网页打开失败',
  DEVICE_DISCONNECTED: '设备或本机驱动连接异常',
  CONTROL_NOT_FOUND: '未找到匹配控件',
  CONTROL_UNSUPPORTED: '控件不支持所需操作',
  ANSWER_TIMEOUT: '等待回答完成超时',
  ANSWER_INVALID: '回答为空或超出大小限制',
}

export const captureDiagnosticLabel = code => diagnostics[code] ?? code
