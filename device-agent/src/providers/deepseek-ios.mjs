import { nativeChat } from '../appium/native-chat.mjs'

export function deepSeekIos(env) {
  return nativeChat(env, {
    profileVariable: 'GEO_IOS_PROFILE',
    platformCode: 'DEEPSEEK',
    channelCode: 'APP_IOS',
    locatorStrategies: ['id', 'accessibility id', 'xpath', '-ios predicate string', '-ios class chain'],
    capabilitiesFor({ bundleId, updatedWDABundleId, xcodeOrgId, xcodeSigningId, usePreinstalledWDA }) {
      if (typeof bundleId !== 'string' || !/^[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)+$/.test(bundleId)) {
        throw new Error('iOS 配置需要已安装 App 的 Bundle ID')
      }
      if (Boolean(xcodeOrgId) !== Boolean(xcodeSigningId)) {
        throw new Error('iOS 配置的 Xcode 团队和签名标识需要同时填写')
      }
      // 保留 App 登录与现有 WDA 实例，签名配置留在本地采集机。
      return {
        platformName: 'iOS',
        'appium:automationName': 'XCUITest',
        'appium:bundleId': bundleId,
        'appium:useNewWDA': false,
        ...(updatedWDABundleId ? { 'appium:updatedWDABundleId': updatedWDABundleId } : {}),
        ...(usePreinstalledWDA === true ? { 'appium:usePreinstalledWDA': true } : {}),
        ...(xcodeOrgId ? { 'appium:xcodeOrgId': xcodeOrgId, 'appium:xcodeSigningId': xcodeSigningId } : {}),
      }
    },
  })
}
