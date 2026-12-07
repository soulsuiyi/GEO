CREATE TABLE monitor_plan (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '监控计划 ID',
    enterprise_id BIGINT NOT NULL COMMENT '所属企业 ID',
    brand_id BIGINT NOT NULL COMMENT '所属品牌 ID',
    name VARCHAR(150) NOT NULL COMMENT '计划名称',
    source_report_id BIGINT NULL COMMENT '用于预填计划的诊断报告 ID',
    question_ids JSON NOT NULL COMMENT '计划选用的问题 ID 列表',
    channel_ids JSON NOT NULL COMMENT '计划选用的采集渠道 ID 列表',
    interval_days INT NOT NULL COMMENT '计划执行间隔天数',
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '计划状态',
    next_run_at DATETIME(6) NOT NULL COMMENT '下次计划执行时间',
    created_by BIGINT NOT NULL COMMENT '创建人账号 ID',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '创建时间',
    KEY ix_plan_scope (enterprise_id, brand_id),
    KEY ix_plan_schedule (status, next_run_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='持续监控计划';

ALTER TABLE brand
    ADD COLUMN domain VARCHAR(253) NULL COMMENT '品牌官网域名',
    ADD COLUMN main_business VARCHAR(300) NULL COMMENT '主营业务',
    ADD COLUMN main_region VARCHAR(150) NULL COMMENT '主营地域';

ALTER TABLE monitor_batch
    ADD COLUMN plan_id BIGINT NULL COMMENT '所属持续监控计划，独立诊断为空',
    ADD KEY ix_batch_plan (enterprise_id, brand_id, plan_id);

ALTER TABLE baseline_report
    ADD COLUMN batch_id BIGINT NULL COMMENT '报告对应的采集批次 ID',
    ADD UNIQUE KEY uk_report_batch (batch_id);

ALTER TABLE monitor_result
    MODIFY COLUMN capture_method VARCHAR(16) NOT NULL COMMENT '采集方式：自动、人工登记或模拟';
