-- Remove foreign keys and CHECK constraints from GEO business tables.
-- Preserve primary keys, unique keys, indexes, column definitions and data.

ALTER TABLE `enterprise`
    DROP CHECK `enterprise_chk_1`;

ALTER TABLE `sys_user`
    DROP CHECK `sys_user_chk_1`,
    DROP CHECK `sys_user_chk_2`;

ALTER TABLE `enterprise_member`
    DROP CHECK `enterprise_member_chk_1`,
    DROP CHECK `enterprise_member_chk_2`,
    DROP FOREIGN KEY `enterprise_member_ibfk_1`,
    DROP FOREIGN KEY `enterprise_member_ibfk_2`;

ALTER TABLE `auth_session`
    DROP CHECK `auth_session_chk_1`,
    DROP FOREIGN KEY `auth_session_ibfk_1`,
    DROP FOREIGN KEY `auth_session_ibfk_2`;

ALTER TABLE `brand`
    DROP CHECK `brand_chk_1`,
    DROP FOREIGN KEY `brand_ibfk_1`;

ALTER TABLE `operation_audit`
    DROP CHECK `operation_audit_chk_1`,
    DROP FOREIGN KEY `operation_audit_ibfk_1`,
    DROP FOREIGN KEY `operation_audit_ibfk_2`,
    DROP FOREIGN KEY `operation_audit_ibfk_3`;

ALTER TABLE `brand_knowledge`
    DROP FOREIGN KEY `brand_knowledge_ibfk_1`,
    DROP FOREIGN KEY `brand_knowledge_ibfk_2`;

ALTER TABLE `knowledge_revision`
    DROP CHECK `knowledge_revision_chk_1`,
    DROP CHECK `knowledge_revision_chk_2`,
    DROP CHECK `knowledge_revision_chk_3`,
    DROP FOREIGN KEY `knowledge_revision_ibfk_1`,
    DROP FOREIGN KEY `knowledge_revision_ibfk_2`;

ALTER TABLE `knowledge_review`
    DROP CHECK `knowledge_review_chk_1`,
    DROP FOREIGN KEY `knowledge_review_ibfk_1`,
    DROP FOREIGN KEY `knowledge_review_ibfk_2`;

ALTER TABLE `question`
    DROP CHECK `question_chk_1`,
    DROP CHECK `question_chk_2`,
    DROP CHECK `question_chk_3`,
    DROP CHECK `question_chk_4`,
    DROP FOREIGN KEY `question_ibfk_1`,
    DROP FOREIGN KEY `question_ibfk_2`,
    DROP FOREIGN KEY `question_ibfk_3`;

ALTER TABLE `question_fact`
    DROP FOREIGN KEY `question_fact_ibfk_1`,
    DROP FOREIGN KEY `question_fact_ibfk_2`;

ALTER TABLE `platform_channel`
    DROP CHECK `platform_channel_chk_1`,
    DROP FOREIGN KEY `platform_channel_ibfk_1`;

ALTER TABLE `monitor_config`
    DROP CHECK `monitor_config_chk_1`,
    DROP FOREIGN KEY `monitor_config_ibfk_1`,
    DROP FOREIGN KEY `monitor_config_ibfk_2`;

ALTER TABLE `brand_monitor_lifecycle`
    DROP FOREIGN KEY `brand_monitor_lifecycle_ibfk_1`;

ALTER TABLE `monitor_batch`
    DROP CHECK `monitor_batch_chk_1`,
    DROP CHECK `monitor_batch_chk_2`,
    DROP FOREIGN KEY `monitor_batch_ibfk_1`;

ALTER TABLE `monitor_task`
    DROP CHECK `monitor_task_chk_1`,
    DROP CHECK `monitor_task_chk_2`,
    DROP FOREIGN KEY `monitor_task_ibfk_1`,
    DROP FOREIGN KEY `monitor_task_ibfk_2`,
    DROP FOREIGN KEY `monitor_task_ibfk_3`;

ALTER TABLE `collection_device`
    DROP CHECK `collection_device_chk_1`,
    DROP CHECK `collection_device_chk_2`;

ALTER TABLE `monitor_attempt`
    DROP CHECK `monitor_attempt_chk_1`,
    DROP CHECK `monitor_attempt_chk_2`,
    DROP FOREIGN KEY `monitor_attempt_ibfk_1`,
    DROP FOREIGN KEY `monitor_attempt_ibfk_2`;

ALTER TABLE `file_asset`
    DROP CHECK `file_asset_chk_1`,
    DROP CHECK `file_asset_chk_2`,
    DROP FOREIGN KEY `file_asset_ibfk_1`;

ALTER TABLE `monitor_result`
    DROP CHECK `monitor_result_chk_1`,
    DROP CHECK `monitor_result_chk_2`,
    DROP CHECK `monitor_result_chk_3`,
    DROP FOREIGN KEY `monitor_result_ibfk_1`;

ALTER TABLE `monitor_result_file`
    DROP FOREIGN KEY `monitor_result_file_ibfk_1`,
    DROP FOREIGN KEY `monitor_result_file_ibfk_2`;

ALTER TABLE `monitor_citation`
    DROP CHECK `monitor_citation_chk_1`,
    DROP CHECK `monitor_citation_chk_2`,
    DROP FOREIGN KEY `monitor_citation_ibfk_1`,
    DROP FOREIGN KEY `monitor_citation_ibfk_2`;

ALTER TABLE `result_assessment`
    DROP FOREIGN KEY `result_assessment_ibfk_1`,
    DROP FOREIGN KEY `result_assessment_ibfk_2`;

ALTER TABLE `fact_check`
    DROP CHECK `fact_check_chk_1`,
    DROP FOREIGN KEY `fact_check_ibfk_1`,
    DROP FOREIGN KEY `fact_check_ibfk_2`,
    DROP FOREIGN KEY `fact_check_ibfk_3`;

ALTER TABLE `gap_finding`
    DROP CHECK `gap_finding_chk_1`,
    DROP FOREIGN KEY `gap_finding_ibfk_1`,
    DROP FOREIGN KEY `gap_finding_ibfk_2`,
    DROP FOREIGN KEY `gap_finding_ibfk_3`;

ALTER TABLE `metric_daily`
    DROP CHECK `metric_daily_chk_1`,
    DROP CHECK `metric_daily_chk_2`,
    DROP CHECK `metric_daily_chk_3`,
    DROP CHECK `metric_daily_chk_4`,
    DROP FOREIGN KEY `metric_daily_ibfk_1`,
    DROP FOREIGN KEY `metric_daily_ibfk_2`;

ALTER TABLE `baseline_report`
    DROP CHECK `baseline_report_chk_1`,
    DROP CHECK `baseline_report_chk_2`,
    DROP FOREIGN KEY `baseline_report_ibfk_1`,
    DROP FOREIGN KEY `baseline_report_ibfk_2`,
    DROP FOREIGN KEY `baseline_report_ibfk_3`;
