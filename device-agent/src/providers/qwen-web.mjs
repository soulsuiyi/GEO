import { browserChat } from './browser-chat.mjs'

export function qwenWeb(env, browser) {
  return browserChat({
    GEO_WEB_COMPOSER_SELECTOR: '[contenteditable="true"][data-placeholder="向千问提问"]',
    GEO_WEB_SEND_SELECTOR: 'button[aria-label="发送消息"]',
    GEO_WEB_ANSWER_SELECTOR: '.markdown-pc-special-class',
    GEO_WEB_ANSWER_READY_SELECTOR: '.qk-markdown-complete',
    GEO_WEB_ANSWER_TEXT_SELECTOR: '.qk-markdown',
    ...env,
  }, {
    home: 'https://www.qianwen.com/',
    platformCode: 'QWEN',
    profileDirectory: 'qwen',
    guest: true,
    isLoginPath: path => /^\/(?:login|sign-in)\/?$/.test(path),
  }, browser)
}
