-- 留空时继承服务端配置，零次重试和零间隔均为有效设置。
ALTER TABLE platform_channel
    ADD COLUMN api_timeout_ms INT NULL COMMENT 'API 单次超时毫秒数，空值继承服务端配置',
    ADD COLUMN api_retries INT NULL COMMENT 'API 最大重试次数，空值继承服务端配置',
    ADD COLUMN api_concurrency INT NULL COMMENT 'API 并发上限，空值继承服务端配置',
    ADD COLUMN api_interval_ms INT NULL COMMENT 'API 请求最小间隔毫秒数，空值继承服务端配置';
