import { nativeChat } from '../appium/native-chat.mjs'

export function deepSeekAndroid(env) {
  return nativeChat(env, {
    profileVariable: 'GEO_ANDROID_PROFILE',
    platformCode: 'DEEPSEEK',
    channelCode: 'APP_ANDROID',
    locatorStrategies: ['id', 'accessibility id', 'xpath', '-android uiautomator'],
    capabilitiesFor({ appPackage, appActivity, appWaitActivity }) {
      if (!appPackage || !appActivity) throw new Error('Android 配置缺少应用包名或启动 Activity')
      return {
        platformName: 'Android',
        'appium:automationName': 'UiAutomator2',
        'appium:appPackage': appPackage,
        'appium:appActivity': appActivity,
        ...(appWaitActivity ? { 'appium:appWaitActivity': appWaitActivity } : {}),
      }
    },
  })
}
