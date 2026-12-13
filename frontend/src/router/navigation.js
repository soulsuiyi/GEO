export const roles = {
  PLATFORM_ADMIN: '平台管理员', ENTERPRISE_ADMIN: '企业管理员',
  OPERATOR: '运营', REVIEWER: '审核', VIEWER: '只读',
}
export const memberRoles = ['VIEWER', 'OPERATOR', 'REVIEWER', 'ENTERPRISE_ADMIN']
export function navigationFor(role) {
  if (role === 'PLATFORM_ADMIN') return [
    { id: 'enterprises', name: '企业管理', icon: 'OfficeBuilding', group: '平台管理' },
    { id: 'platform-config', name: '平台与渠道配置', icon: 'SetUp', group: '平台管理' },
  ]
  return [
    { id: 'diagnosis', name: 'AI 可见度诊断', icon: 'Aim', group: 'GEO 分析' },
    { id: 'monitoring', name: 'GEO 效果监测', icon: 'TrendCharts', group: 'GEO 分析' },
    { id: 'knowledge', name: '云知识库', icon: 'Collection', group: '内容管理' },
    { id: 'questions', name: '问题库', icon: 'ChatLineSquare', group: '内容管理' },
    { id: 'brands', name: '品牌管理', icon: 'PriceTag', group: '系统管理' },
    ...(role === 'ENTERPRISE_ADMIN' ? [
      { id: 'collection-accounts', name: '采集账号', icon: 'Key', group: '系统管理' },
      { id: 'members', name: '成员管理', icon: 'User', group: '系统管理' },
    ] : []),
  ]
}
