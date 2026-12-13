package com.geomonitor.monitoring.repository.projection;

/** 单批次按 monitor_task.channel_id 汇总总题量和成功数，保留全部失败的渠道。 */
public record ApiChannelCount(long channelId, int total, int succeeded) {}
