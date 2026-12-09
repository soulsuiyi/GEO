const labels = {
  WEB: '网页端',
  APP_ANDROID: 'Android App',
  APP_IOS: 'iOS App',
  DESKTOP_WINDOWS: 'Windows 客户端',
}

export const channelLabel = code => labels[code] ?? code
