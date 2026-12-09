const labels = {
  WEB: '网页端',
  APP_ANDROID: 'Android App',
  APP_IOS: 'iOS App',
  DESKTOP_WINDOWS: 'Windows 客户端',
}

export const channelLabel = code => labels[code] ?? code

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
