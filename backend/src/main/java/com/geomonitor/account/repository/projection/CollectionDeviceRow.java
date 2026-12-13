package com.geomonitor.account.repository.projection;

/**
 * 企业设备选择项。
 *
 * @param id collection_device.id，采集设备ID
 * @param deviceCode collection_device.device_code，管理及定位设备的编码
 * @param deviceType collection_device.device_type，设备类型
 * @param status collection_device.status，设备启停状态
 * @param credentialConfigured collection_device.agent_credential_hash 非空时为真，响应不携带摘要
 */
public record CollectionDeviceRow(long id, String deviceCode, String deviceType, String status,
                                  boolean credentialConfigured) {}
