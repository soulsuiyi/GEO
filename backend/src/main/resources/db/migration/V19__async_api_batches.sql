-- 空状态仅用于历史、模拟和设备批次，升级时不重新派发历史任务。
ALTER TABLE monitor_batch
    ADD COLUMN api_status VARCHAR(16) NULL COMMENT '异步 API 批次状态，PENDING 待执行、RUNNING 执行中、PAUSED 暂停、CANCELLED 取消、SUCCEEDED 成功、PARTIAL 部分失败、FAILED 失败',
    ADD COLUMN api_actor BIGINT NULL COMMENT '发起 API 批次的用户编号，定时任务使用计划创建人',
    ADD COLUMN api_fingerprint CHAR(64) NULL COMMENT '运行期间的诊断题集与渠道指纹，完成或取消后释放',
    ADD UNIQUE KEY uk_api_inflight (enterprise_id,brand_id,api_fingerprint),
    ADD KEY ix_api_batch (enterprise_id,brand_id,plan_id,api_status,id);

ALTER TABLE monitor_task
    ADD KEY ix_api_platform_lease (channel_id,status,lease_expires_at);

ALTER TABLE platform
    ADD COLUMN api_next_at DATETIME(6) NULL COMMENT '本平台下一次允许派发 API 请求的北京时间，多实例共享';
