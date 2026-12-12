import { browserChat } from './browser-chat.mjs'

export function qwenWeb(env, browser) {
  return browserChat(env, {
    home: 'https://www.qianwen.com/',
    platformCode: 'QWEN',
    profileDirectory: 'qwen',
    isLoginPath: path => /^\/(?:login|sign-in)\/?$/.test(path),
  }, browser)
}
