-- 停止旧版本写入后执行，将历史 UTC DATETIME 转成东八区墙钟时间。
-- 显式更新带自动更新属性的列，保留事件原来的实际时刻。
-- 趋势和渠道对照直接读取结果时间分组，本次迁移后按北京时间重新计算。
ALTER TABLE manual_capture_review
    MODIFY COLUMN captured_at DATETIME(6) NOT NULL COMMENT '实际采样时间，北京时间（UTC+8）';

START TRANSACTION;
UPDATE `auth_session` SET `expires_at`=DATE_ADD(`expires_at`,INTERVAL 8 HOUR),
    `revoked_at`=DATE_ADD(`revoked_at`,INTERVAL 8 HOUR),
    `created_at`=DATE_ADD(`created_at`,INTERVAL 8 HOUR);
UPDATE `baseline_report` SET `window_start`=DATE_ADD(`window_start`,INTERVAL 8 HOUR),
    `window_end`=DATE_ADD(`window_end`,INTERVAL 8 HOUR),
    `created_at`=DATE_ADD(`created_at`,INTERVAL 8 HOUR);
UPDATE `brand` SET `created_at`=DATE_ADD(`created_at`,INTERVAL 8 HOUR);
UPDATE `brand_knowledge` SET `created_at`=DATE_ADD(`created_at`,INTERVAL 8 HOUR);
UPDATE `brand_monitor_lifecycle` SET `closed_at`=DATE_ADD(`closed_at`,INTERVAL 8 HOUR);
UPDATE `collection_account` SET `created_at`=DATE_ADD(`created_at`,INTERVAL 8 HOUR),
    `updated_at`=DATE_ADD(`updated_at`,INTERVAL 8 HOUR);
UPDATE `collection_account_brand` SET `created_at`=DATE_ADD(`created_at`,INTERVAL 8 HOUR);
UPDATE `collection_account_session` SET `verified_at`=DATE_ADD(`verified_at`,INTERVAL 8 HOUR),
    `disabled_at`=DATE_ADD(`disabled_at`,INTERVAL 8 HOUR),
    `probe_requested_at`=DATE_ADD(`probe_requested_at`,INTERVAL 8 HOUR);
UPDATE `collection_device` SET `lease_expires_at`=DATE_ADD(`lease_expires_at`,INTERVAL 8 HOUR);
UPDATE `enterprise` SET `created_at`=DATE_ADD(`created_at`,INTERVAL 8 HOUR);
UPDATE `enterprise_member` SET `created_at`=DATE_ADD(`created_at`,INTERVAL 8 HOUR);
UPDATE `fact_check` SET `checked_at`=DATE_ADD(`checked_at`,INTERVAL 8 HOUR);
UPDATE `file_asset` SET `retain_until`=DATE_ADD(`retain_until`,INTERVAL 8 HOUR),
    `created_at`=DATE_ADD(`created_at`,INTERVAL 8 HOUR);
UPDATE `gap_finding` SET `created_at`=DATE_ADD(`created_at`,INTERVAL 8 HOUR);
UPDATE `knowledge_review` SET `reviewed_at`=DATE_ADD(`reviewed_at`,INTERVAL 8 HOUR);
UPDATE `knowledge_revision` SET `effective_at`=DATE_ADD(`effective_at`,INTERVAL 8 HOUR),
    `expires_at`=DATE_ADD(`expires_at`,INTERVAL 8 HOUR),
    `created_at`=DATE_ADD(`created_at`,INTERVAL 8 HOUR);
UPDATE `manual_capture_review` SET `captured_at`=DATE_ADD(`captured_at`,INTERVAL 8 HOUR),
    `submitted_at`=DATE_ADD(`submitted_at`,INTERVAL 8 HOUR),
    `reviewed_at`=DATE_ADD(`reviewed_at`,INTERVAL 8 HOUR);
UPDATE `metric_daily` SET `calculated_at`=DATE_ADD(`calculated_at`,INTERVAL 8 HOUR);
UPDATE `monitor_attempt` SET `started_at`=DATE_ADD(`started_at`,INTERVAL 8 HOUR),
    `finished_at`=DATE_ADD(`finished_at`,INTERVAL 8 HOUR);
UPDATE `monitor_batch` SET `window_start`=DATE_ADD(`window_start`,INTERVAL 8 HOUR),
    `window_end`=DATE_ADD(`window_end`,INTERVAL 8 HOUR),
    `created_at`=DATE_ADD(`created_at`,INTERVAL 8 HOUR);
UPDATE `monitor_citation` SET `verified_at`=DATE_ADD(`verified_at`,INTERVAL 8 HOUR);
UPDATE `monitor_config` SET `updated_at`=DATE_ADD(`updated_at`,INTERVAL 8 HOUR);
UPDATE `monitor_plan` SET `next_run_at`=DATE_ADD(`next_run_at`,INTERVAL 8 HOUR),
    `created_at`=DATE_ADD(`created_at`,INTERVAL 8 HOUR);
UPDATE `monitor_result` SET `captured_at`=DATE_ADD(`captured_at`,INTERVAL 8 HOUR),
    `retain_until`=DATE_ADD(`retain_until`,INTERVAL 8 HOUR);
UPDATE `monitor_task` SET `scheduled_at`=DATE_ADD(`scheduled_at`,INTERVAL 8 HOUR),
    `dispatched_at`=DATE_ADD(`dispatched_at`,INTERVAL 8 HOUR),
    `next_retry_at`=DATE_ADD(`next_retry_at`,INTERVAL 8 HOUR),
    `started_at`=DATE_ADD(`started_at`,INTERVAL 8 HOUR),
    `completed_at`=DATE_ADD(`completed_at`,INTERVAL 8 HOUR),
    `lease_expires_at`=DATE_ADD(`lease_expires_at`,INTERVAL 8 HOUR);
UPDATE `operation_audit` SET `created_at`=DATE_ADD(`created_at`,INTERVAL 8 HOUR);
UPDATE `question` SET `confirmed_at`=DATE_ADD(`confirmed_at`,INTERVAL 8 HOUR),
    `created_at`=DATE_ADD(`created_at`,INTERVAL 8 HOUR),
    `updated_at`=DATE_ADD(`updated_at`,INTERVAL 8 HOUR);
UPDATE `result_assessment` SET `assessed_at`=DATE_ADD(`assessed_at`,INTERVAL 8 HOUR);
UPDATE `sys_user` SET `created_at`=DATE_ADD(`created_at`,INTERVAL 8 HOUR);
COMMIT;
