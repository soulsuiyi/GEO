import { browserChat } from './browser-chat.mjs'

export function deepSeekWeb(env, browser) {
  return browserChat(env, {
    home: 'https://chat.deepseek.com/',
    platformCode: 'DEEPSEEK',
    profileDirectory: 'deepseek',
    isLoginPath: path => path === '/sign_in' || path === '/sign_in/',
  }, browser)
}
