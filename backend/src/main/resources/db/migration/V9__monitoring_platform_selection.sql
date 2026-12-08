ALTER TABLE monitor_batch
    ADD COLUMN platform_snapshot JSON NULL COMMENT '批次发起时选择的平台及渠道快照，历史批次可能为空。';

ALTER TABLE monitor_plan
    ADD COLUMN collection_mode VARCHAR(16) NOT NULL DEFAULT 'SIMULATED' COMMENT '采集模式，SIMULATED 为模拟，API 为真实接口。';
