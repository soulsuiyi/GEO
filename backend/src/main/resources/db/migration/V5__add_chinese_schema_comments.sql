-- Add Chinese comments from the V1.9 development specification.
-- MODIFY COLUMN restates each existing definition to preserve its attributes.

ALTER TABLE `enterprise`
    COMMENT = '保存 SaaS 企业身份和状态。',
    MODIFY COLUMN `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，系统自动生成。',
    MODIFY COLUMN `code` varchar(64) NOT NULL COMMENT '全局唯一的企业业务编码。',
    MODIFY COLUMN `name` varchar(150) NOT NULL COMMENT '供页面展示的名称。',
    MODIFY COLUMN `status` varchar(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '企业状态，ACTIVE 为启用，DISABLED 为停用。',
    MODIFY COLUMN `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '记录创建时间。';

ALTER TABLE `sys_user`
    COMMENT = '保存登录身份、凭据摘要及平台角色。',
    MODIFY COLUMN `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，系统自动生成。',
    MODIFY COLUMN `login_name` varchar(128) NOT NULL COMMENT '全局唯一的账号登录名。',
    MODIFY COLUMN `password_hash` varchar(255) NOT NULL COMMENT '用于验证用户口令的哈希值。',
    MODIFY COLUMN `status` varchar(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '账号状态，ACTIVE 为启用，DISABLED 为停用。',
    MODIFY COLUMN `platform_role` varchar(24) NOT NULL DEFAULT 'NONE' COMMENT '平台角色，NONE 为普通账号，PLATFORM_ADMIN 为平台管理员。',
    MODIFY COLUMN `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '记录创建时间。';

ALTER TABLE `enterprise_member`
    COMMENT = '建立企业与账号的关系，同一企业内每个账号最多有一条成员关系。',
    MODIFY COLUMN `enterprise_id` bigint NOT NULL COMMENT '所属企业 ID，关联企业表。',
    MODIFY COLUMN `user_id` bigint NOT NULL COMMENT '关联的账号 ID。',
    MODIFY COLUMN `role` varchar(24) NOT NULL COMMENT '企业内角色，如企业管理员、运营、审核或只读。',
    MODIFY COLUMN `status` varchar(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '成员关系状态，ACTIVE 为有效，DISABLED 为停用。',
    MODIFY COLUMN `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '记录创建时间。';

ALTER TABLE `auth_session`
    COMMENT = '记录刷新令牌摘要、活动范围和会话撤销。',
    MODIFY COLUMN `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，系统自动生成。',
    MODIFY COLUMN `user_id` bigint NOT NULL COMMENT '关联的账号 ID。',
    MODIFY COLUMN `enterprise_id` bigint DEFAULT NULL COMMENT '企业会话关联企业，平台会话为空。',
    MODIFY COLUMN `session_scope` varchar(16) NOT NULL COMMENT '会话范围，ENTERPRISE 为企业会话，PLATFORM 为平台会话。',
    MODIFY COLUMN `refresh_token_hash` binary(32) NOT NULL COMMENT '刷新令牌的二进制摘要，用于查找和比较。',
    MODIFY COLUMN `expires_at` datetime(6) NOT NULL COMMENT '刷新会话的到期时间。',
    MODIFY COLUMN `revoked_at` datetime(6) DEFAULT NULL COMMENT '会话撤销时间，尚未撤销时为空。',
    MODIFY COLUMN `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '记录创建时间。';

ALTER TABLE `brand`
    COMMENT = '保存所属企业及企业内唯一的品牌编码。',
    MODIFY COLUMN `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，系统自动生成。',
    MODIFY COLUMN `enterprise_id` bigint NOT NULL COMMENT '所属企业 ID，关联企业表。',
    MODIFY COLUMN `code` varchar(64) NOT NULL COMMENT '在所属企业内唯一的品牌业务编码。',
    MODIFY COLUMN `name` varchar(150) NOT NULL COMMENT '供页面展示的名称。',
    MODIFY COLUMN `status` varchar(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '品牌状态，ACTIVE 为启用，DISABLED 为停用。',
    MODIFY COLUMN `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '记录创建时间。';

ALTER TABLE `operation_audit`
    COMMENT = '保留企业、品牌、操作者、操作结果及链路标识。',
    MODIFY COLUMN `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，系统自动生成。',
    MODIFY COLUMN `enterprise_id` bigint DEFAULT NULL COMMENT '被审计操作所属的企业，平台级操作可为空。',
    MODIFY COLUMN `brand_id` bigint DEFAULT NULL COMMENT '被审计操作关联的品牌，与企业匹配，无品牌时为空。',
    MODIFY COLUMN `actor_user_id` bigint DEFAULT NULL COMMENT '执行操作的账号 ID，系统操作可为空。',
    MODIFY COLUMN `action` varchar(64) NOT NULL COMMENT '审计动作编码，标识实际执行的操作。',
    MODIFY COLUMN `object_type` varchar(48) NOT NULL COMMENT '审计操作对象的类型。',
    MODIFY COLUMN `object_id` bigint DEFAULT NULL COMMENT '审计操作对象的标识，无具体对象时可为空。',
    MODIFY COLUMN `outcome` varchar(16) NOT NULL COMMENT '审计操作的结果，如成功、失败或拒绝。',
    MODIFY COLUMN `trace_id` varchar(64) NOT NULL COMMENT '链路跟踪标识，用于关联审计与服务日志。',
    MODIFY COLUMN `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '记录创建时间。';

ALTER TABLE `brand_knowledge`
    COMMENT = '记录品牌事实条目及其当前生效版本。',
    MODIFY COLUMN `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，系统自动生成。',
    MODIFY COLUMN `enterprise_id` bigint NOT NULL COMMENT '所属企业 ID，关联企业表。',
    MODIFY COLUMN `brand_id` bigint NOT NULL COMMENT '所属品牌 ID，随企业 ID 校验归属。',
    MODIFY COLUMN `active_revision_id` bigint DEFAULT NULL COMMENT '当前生效的本条事实版本 ID，未生效时为空。',
    MODIFY COLUMN `created_by` bigint NOT NULL COMMENT '创建记录的账号 ID。',
    MODIFY COLUMN `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '记录创建时间。';

ALTER TABLE `knowledge_revision`
    COMMENT = '保留事实正文、证据、有效期及审核状态。',
    MODIFY COLUMN `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，系统自动生成。',
    MODIFY COLUMN `knowledge_id` bigint NOT NULL COMMENT '关联的品牌事实条目 ID。',
    MODIFY COLUMN `revision_no` int NOT NULL COMMENT '同一条事实下从 1 开始的修订序号。',
    MODIFY COLUMN `fact_content` text NOT NULL COMMENT '本次修订保存的品牌事实正文。',
    MODIFY COLUMN `evidence_url` varchar(2048) DEFAULT NULL COMMENT '事实版本的证据链接，未提供时为空。',
    MODIFY COLUMN `effective_at` datetime(6) DEFAULT NULL COMMENT '事实版本生效时间，允许未设置。',
    MODIFY COLUMN `expires_at` datetime(6) DEFAULT NULL COMMENT '事实版本的失效时间，未设置时为空。',
    MODIFY COLUMN `status` varchar(16) NOT NULL DEFAULT 'DRAFT' COMMENT '版本状态，草稿、待审、通过或驳回。',
    MODIFY COLUMN `created_by` bigint NOT NULL COMMENT '创建记录的账号 ID。',
    MODIFY COLUMN `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '记录创建时间。';

ALTER TABLE `knowledge_review`
    COMMENT = '逐次保存事实版本的审核人、结论和时间。',
    MODIFY COLUMN `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，系统自动生成。',
    MODIFY COLUMN `revision_id` bigint NOT NULL COMMENT '关联的事实修订版本 ID。',
    MODIFY COLUMN `reviewer_id` bigint NOT NULL COMMENT '执行审核的账号 ID。',
    MODIFY COLUMN `decision` varchar(16) NOT NULL COMMENT '审核结论，APPROVED 为通过，REJECTED 为驳回。',
    MODIFY COLUMN `reason` varchar(1000) DEFAULT NULL COMMENT '审核原因或备注，可为空。',
    MODIFY COLUMN `reviewed_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '审核发生时间。';

ALTER TABLE `question`
    COMMENT = '保存各品牌监测问题、分类和人工确认状态。',
    MODIFY COLUMN `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，系统自动生成。',
    MODIFY COLUMN `enterprise_id` bigint NOT NULL COMMENT '所属企业 ID，关联企业表。',
    MODIFY COLUMN `brand_id` bigint NOT NULL COMMENT '所属品牌 ID，随企业 ID 校验归属。',
    MODIFY COLUMN `category` varchar(32) NOT NULL COMMENT '问题分类，如品牌认知、产品咨询、购买决策或纠错。',
    MODIFY COLUMN `user_perspective` varchar(24) NOT NULL COMMENT '问题模拟的用户视角，如决策者、使用者或对比者。',
    MODIFY COLUMN `intent_type` varchar(24) NOT NULL COMMENT '问题意图，如了解、比较、验证、避坑或购买。',
    MODIFY COLUMN `question_text` text NOT NULL COMMENT '可用于发起监测的问题正文。',
    MODIFY COLUMN `standard_answer` text COMMENT '问题对应的人工维护标准答案，尚未填写时为空。',
    MODIFY COLUMN `priority` varchar(16) NOT NULL DEFAULT 'GENERAL' COMMENT '问题优先级，CORE 为核心，GENERAL 为一般。',
    MODIFY COLUMN `source_type` varchar(16) NOT NULL COMMENT '问题来源，MANUAL 为手工录入，IMPORT 为导入，AI 为辅助出题。',
    MODIFY COLUMN `status` varchar(16) NOT NULL DEFAULT 'DRAFT' COMMENT '问题状态，草稿、启用或停用。启用前须记录确认人和时间。',
    MODIFY COLUMN `confirmed_by` bigint DEFAULT NULL COMMENT '确认问题的本企业成员账号 ID。',
    MODIFY COLUMN `confirmed_at` datetime(6) DEFAULT NULL COMMENT '问题通过人工确认的时间。',
    MODIFY COLUMN `created_by` bigint NOT NULL COMMENT '创建记录的账号 ID。',
    MODIFY COLUMN `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '记录创建时间。',
    MODIFY COLUMN `updated_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6) COMMENT '记录最后一次更新时间。';

ALTER TABLE `question_fact`
    COMMENT = '一个问题可关联同品牌的多条事实，组合主键去重。',
    MODIFY COLUMN `enterprise_id` bigint NOT NULL COMMENT '所属企业 ID，关联企业表。',
    MODIFY COLUMN `brand_id` bigint NOT NULL COMMENT '所属品牌 ID，随企业 ID 校验归属。',
    MODIFY COLUMN `question_id` bigint NOT NULL COMMENT '采集或关联所用的问题 ID。',
    MODIFY COLUMN `knowledge_id` bigint NOT NULL COMMENT '关联的品牌事实条目 ID。';

ALTER TABLE `platform`
    COMMENT = '保存可用于监测的平台字典。',
    MODIFY COLUMN `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，系统自动生成。',
    MODIFY COLUMN `code` varchar(48) NOT NULL COMMENT '全局唯一的监测平台编码。',
    MODIFY COLUMN `name` varchar(100) NOT NULL COMMENT '供页面展示的名称。',
    MODIFY COLUMN `enabled` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否允许使用此记录。';

ALTER TABLE `platform_channel`
    COMMENT = '按平台记录 API 或真实端渠道及调用配置。',
    MODIFY COLUMN `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，系统自动生成。',
    MODIFY COLUMN `platform_id` bigint NOT NULL COMMENT '所属监测平台 ID。',
    MODIFY COLUMN `code` varchar(48) NOT NULL COMMENT '在所属平台内唯一的渠道编码。',
    MODIFY COLUMN `source_layer` varchar(16) NOT NULL COMMENT '来源层，API 为接口采集，REAL 为真实端采集。',
    MODIFY COLUMN `endpoint_url` varchar(2048) DEFAULT NULL COMMENT '渠道请求端点，未配置时为空。',
    MODIFY COLUMN `secret_ref` varchar(255) DEFAULT NULL COMMENT '受控密钥的引用标识，未配置时为空。',
    MODIFY COLUMN `enabled` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否允许使用此记录。';

ALTER TABLE `monitor_config`
    COMMENT = '存放全局、企业和品牌级覆盖项。',
    MODIFY COLUMN `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，系统自动生成。',
    MODIFY COLUMN `enterprise_id` bigint DEFAULT NULL COMMENT '配置所属企业，全局默认项为空。',
    MODIFY COLUMN `brand_id` bigint DEFAULT NULL COMMENT '配置所属品牌，企业级或全局默认项为空。',
    MODIFY COLUMN `scope_enterprise` bigint GENERATED ALWAYS AS (coalesce(`enterprise_id`,0)) STORED COMMENT '用于配置唯一键的企业作用域，企业为空时生成 0。',
    MODIFY COLUMN `scope_brand` bigint GENERATED ALWAYS AS (coalesce(`brand_id`,0)) STORED COMMENT '用于配置唯一键的品牌作用域，品牌为空时生成 0。',
    MODIFY COLUMN `config_key` varchar(64) NOT NULL COMMENT '配置项键，同一有效作用域下唯一。',
    MODIFY COLUMN `config_value` json NOT NULL COMMENT '配置项的 JSON 值，数据类型随配置项定义。',
    MODIFY COLUMN `updated_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6) COMMENT '记录最后一次更新时间。';

ALTER TABLE `brand_monitor_lifecycle`
    COMMENT = '记录结案时间，为证据保留期限提供起算依据。',
    MODIFY COLUMN `brand_id` bigint NOT NULL COMMENT '品牌 ID，也是本表主键。',
    MODIFY COLUMN `enterprise_id` bigint NOT NULL COMMENT '所属企业 ID，关联企业表。',
    MODIFY COLUMN `closed_at` datetime(6) DEFAULT NULL COMMENT '品牌监测结案时间，未结案时为空。';

ALTER TABLE `monitor_batch`
    COMMENT = '记录定时或手动发起的批次、归属和时间窗口。',
    MODIFY COLUMN `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，系统自动生成。',
    MODIFY COLUMN `enterprise_id` bigint NOT NULL COMMENT '所属企业 ID，关联企业表。',
    MODIFY COLUMN `brand_id` bigint NOT NULL COMMENT '所属品牌 ID，随企业 ID 校验归属。',
    MODIFY COLUMN `trigger_type` varchar(16) NOT NULL COMMENT '批次触发方式，SCHEDULED 为定时，MANUAL 为手动。',
    MODIFY COLUMN `batch_key` varchar(128) NOT NULL COMMENT '企业和品牌内唯一的批次业务键。',
    MODIFY COLUMN `window_start` datetime(6) NOT NULL COMMENT '采样或统计窗口起始时间。',
    MODIFY COLUMN `window_end` datetime(6) NOT NULL COMMENT '采样或统计窗口结束时间，晚于起始时间。',
    MODIFY COLUMN `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '记录创建时间。';

ALTER TABLE `monitor_task`
    COMMENT = '记录一个批次中某个问题、渠道和轮次的执行状态。',
    MODIFY COLUMN `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，系统自动生成。',
    MODIFY COLUMN `enterprise_id` bigint NOT NULL COMMENT '所属企业 ID，关联企业表。',
    MODIFY COLUMN `brand_id` bigint NOT NULL COMMENT '所属品牌 ID，随企业 ID 校验归属。',
    MODIFY COLUMN `batch_id` bigint NOT NULL COMMENT '所属采集批次 ID。',
    MODIFY COLUMN `question_id` bigint NOT NULL COMMENT '采集或关联所用的问题 ID。',
    MODIFY COLUMN `channel_id` bigint NOT NULL COMMENT '本次执行使用的采集渠道 ID。',
    MODIFY COLUMN `round_no` int NOT NULL COMMENT '同一批次、问题及渠道下的采样轮次。',
    MODIFY COLUMN `scheduled_at` datetime(6) NOT NULL COMMENT '任务计划执行的时间。',
    MODIFY COLUMN `status` varchar(20) NOT NULL DEFAULT 'PENDING' COMMENT '任务状态，待执行、运行中、成功、失败、待重试、暂停或取消。',
    MODIFY COLUMN `dispatched_at` datetime(6) DEFAULT NULL COMMENT '此次任务的投递记录时间，未投递时可为空。',
    MODIFY COLUMN `next_retry_at` datetime(6) DEFAULT NULL COMMENT '下次允许重试的时间，未安排重试时为空。',
    MODIFY COLUMN `started_at` datetime(6) DEFAULT NULL COMMENT '实际开始执行的时间。',
    MODIFY COLUMN `completed_at` datetime(6) DEFAULT NULL COMMENT '任务完成时间，任务未结束时可为空。',
    MODIFY COLUMN `lease_token` binary(16) DEFAULT NULL COMMENT '独占执行权令牌，用于识别当前持有人。',
    MODIFY COLUMN `lease_expires_at` datetime(6) DEFAULT NULL COMMENT '独占执行权到期时间，未持有时可为空。',
    MODIFY COLUMN `outcome_code` varchar(64) DEFAULT NULL COMMENT '任务执行结论或失败原因编码。',
    MODIFY COLUMN `query_params` json DEFAULT NULL COMMENT '任务执行参数的 JSON 配置。';

ALTER TABLE `collection_device`
    COMMENT = '记录设备类型、可用性和独占执行权。',
    MODIFY COLUMN `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，系统自动生成。',
    MODIFY COLUMN `device_code` varchar(100) NOT NULL COMMENT '采集设备的唯一编码。',
    MODIFY COLUMN `device_type` varchar(24) NOT NULL COMMENT '设备类型，PC、ANDROID 或 IOS。',
    MODIFY COLUMN `status` varchar(16) NOT NULL DEFAULT 'ENABLED' COMMENT '设备状态，可用、暂停或停用。',
    MODIFY COLUMN `lease_token` binary(16) DEFAULT NULL COMMENT '独占执行权令牌，用于识别当前持有人。',
    MODIFY COLUMN `lease_expires_at` datetime(6) DEFAULT NULL COMMENT '独占执行权到期时间，未持有时可为空。';

ALTER TABLE `monitor_attempt`
    COMMENT = '逐次记录设备、执行状态、异常及耗时。',
    MODIFY COLUMN `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，系统自动生成。',
    MODIFY COLUMN `task_id` bigint NOT NULL COMMENT '所属采集任务 ID。',
    MODIFY COLUMN `attempt_no` int NOT NULL COMMENT '同一任务的执行尝试序号，从 1 开始。',
    MODIFY COLUMN `device_id` bigint DEFAULT NULL COMMENT '本次尝试使用的设备 ID，无关联设备时可为空。',
    MODIFY COLUMN `status` varchar(16) NOT NULL COMMENT '执行状态，运行中、成功、失败、暂停或执行权过期。',
    MODIFY COLUMN `error_code` varchar(64) DEFAULT NULL COMMENT '本次执行的错误编码，未报错时可为空。',
    MODIFY COLUMN `error_message` varchar(1000) DEFAULT NULL COMMENT '本次执行的错误说明，未报错时可为空。',
    MODIFY COLUMN `started_at` datetime(6) NOT NULL COMMENT '实际开始执行的时间。',
    MODIFY COLUMN `finished_at` datetime(6) DEFAULT NULL COMMENT '本次尝试结束时间，未结束时可为空。',
    MODIFY COLUMN `duration_ms` bigint DEFAULT NULL COMMENT '单次执行耗时，单位毫秒。';

ALTER TABLE `file_asset`
    COMMENT = '保存文件归属、对象键、元数据和保留期限。',
    MODIFY COLUMN `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，系统自动生成。',
    MODIFY COLUMN `enterprise_id` bigint NOT NULL COMMENT '所属企业 ID，关联企业表。',
    MODIFY COLUMN `brand_id` bigint NOT NULL COMMENT '所属品牌 ID，随企业 ID 校验归属。',
    MODIFY COLUMN `object_key` varbinary(700) NOT NULL COMMENT '文件存储内部对象键，全局唯一。',
    MODIFY COLUMN `display_name` varchar(255) NOT NULL COMMENT '文件展示名称。',
    MODIFY COLUMN `content_type` varchar(128) DEFAULT NULL COMMENT '文件的媒体类型，未知时可为空。',
    MODIFY COLUMN `size_bytes` bigint NOT NULL COMMENT '文件大小，单位字节。',
    MODIFY COLUMN `status` varchar(16) NOT NULL DEFAULT 'READY' COMMENT '文件状态，READY 为可访问，DELETED 为已删除。',
    MODIFY COLUMN `retain_until` datetime(6) DEFAULT NULL COMMENT '证据或文件达到保留期限的时间，未确定期限时为空。',
    MODIFY COLUMN `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '记录创建时间。';

ALTER TABLE `monitor_result`
    COMMENT = '记录单个任务的回答原文、来源与采集快照。',
    MODIFY COLUMN `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，系统自动生成。',
    MODIFY COLUMN `enterprise_id` bigint NOT NULL COMMENT '所属企业 ID，关联企业表。',
    MODIFY COLUMN `brand_id` bigint NOT NULL COMMENT '所属品牌 ID，随企业 ID 校验归属。',
    MODIFY COLUMN `task_id` bigint NOT NULL COMMENT '所属采集任务 ID。',
    MODIFY COLUMN `source_layer` varchar(16) NOT NULL COMMENT '来源层，API 为接口采集，REAL 为真实端采集。',
    MODIFY COLUMN `capture_method` varchar(16) NOT NULL COMMENT '采集方式，AUTOMATED 为自动，MANUAL 为人工登记。',
    MODIFY COLUMN `question_snapshot` text NOT NULL COMMENT '实际执行采集时的问题文本快照。',
    MODIFY COLUMN `standard_answer_snapshot` text COMMENT '采集时使用的标准答案副本，未设置时为空。',
    MODIFY COLUMN `fact_versions_snapshot` json NOT NULL COMMENT '采集时用于判断的事实版本快照。',
    MODIFY COLUMN `sampling_snapshot` json NOT NULL COMMENT '实际执行时渠道、采集方式和参数的快照。',
    MODIFY COLUMN `answer_full_text` mediumtext NOT NULL COMMENT '采集到的回答全文。',
    MODIFY COLUMN `raw_response_sha256` binary(32) DEFAULT NULL COMMENT '采集原始响应的 SHA-256 摘要，未计算时为空。',
    MODIFY COLUMN `model_version` varchar(100) DEFAULT NULL COMMENT '平台返回的模型版本，平台未提供时为空。',
    MODIFY COLUMN `captured_at` datetime(6) NOT NULL COMMENT '实际取得回答的时间。',
    MODIFY COLUMN `retain_until` datetime(6) DEFAULT NULL COMMENT '证据或文件达到保留期限的时间，未确定期限时为空。';

ALTER TABLE `monitor_result_file`
    COMMENT = '关联同企业、同品牌的结果和受控文件。',
    MODIFY COLUMN `enterprise_id` bigint NOT NULL COMMENT '所属企业 ID，关联企业表。',
    MODIFY COLUMN `brand_id` bigint NOT NULL COMMENT '所属品牌 ID，随企业 ID 校验归属。',
    MODIFY COLUMN `result_id` bigint NOT NULL COMMENT '对应的监测结果 ID。',
    MODIFY COLUMN `file_id` bigint NOT NULL COMMENT '关联的受控文件 ID。';

ALTER TABLE `monitor_citation`
    COMMENT = '逐条记录回答引用、片段及核验结果。',
    MODIFY COLUMN `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，系统自动生成。',
    MODIFY COLUMN `result_id` bigint NOT NULL COMMENT '对应的监测结果 ID。',
    MODIFY COLUMN `sequence_no` int NOT NULL COMMENT '同一监测结果中引用的出现序号，从 1 开始。',
    MODIFY COLUMN `source_url` varchar(2048) DEFAULT NULL COMMENT '引用指向的来源链接，无法取得时为空。',
    MODIFY COLUMN `cited_snippet` text COMMENT '引用对应的原文片段，无法取得时为空。',
    MODIFY COLUMN `verification_status` varchar(16) NOT NULL DEFAULT 'PENDING' COMMENT '引用的核验状态，待核验、有效或无效。',
    MODIFY COLUMN `verified_by` bigint DEFAULT NULL COMMENT '引用核验人账号 ID，自动核验时可为空。',
    MODIFY COLUMN `verified_at` datetime(6) DEFAULT NULL COMMENT '引用核验时间，待核验时可为空。';

ALTER TABLE `result_assessment`
    COMMENT = '按口径版本保存单条回答是否提及或推荐品牌。',
    MODIFY COLUMN `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，系统自动生成。',
    MODIFY COLUMN `result_id` bigint NOT NULL COMMENT '对应的监测结果 ID。',
    MODIFY COLUMN `rule_version` varchar(40) NOT NULL COMMENT '用于评估、汇总或生成报告的统计口径版本。',
    MODIFY COLUMN `mentioned` tinyint(1) DEFAULT NULL COMMENT '回答是否提及目标品牌，尚未判定时为空。',
    MODIFY COLUMN `recommended` tinyint(1) DEFAULT NULL COMMENT '回答是否推荐目标品牌，尚未判定时为空。',
    MODIFY COLUMN `assessed_by` bigint DEFAULT NULL COMMENT '结果判定人账号 ID，自动判定时可为空。',
    MODIFY COLUMN `assessed_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '结果判定时间。';

ALTER TABLE `fact_check`
    COMMENT = '在结果判定内逐项核对采集所用的事实版本。',
    MODIFY COLUMN `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，系统自动生成。',
    MODIFY COLUMN `assessment_id` bigint NOT NULL COMMENT '监测结果判定记录 ID。',
    MODIFY COLUMN `revision_id` bigint NOT NULL COMMENT '关联的事实修订版本 ID。',
    MODIFY COLUMN `verdict` varchar(16) NOT NULL DEFAULT 'PENDING' COMMENT '事实核验结论，待核验、正确、错误或无法判定。',
    MODIFY COLUMN `evidence_excerpt` text COMMENT '支持核验或缺口判断的回答原文摘录。',
    MODIFY COLUMN `checked_by` bigint DEFAULT NULL COMMENT '事实核验人账号 ID，自动判定时可为空。',
    MODIFY COLUMN `checked_at` datetime(6) DEFAULT NULL COMMENT '事实核验时间，尚未核验时可为空。';

ALTER TABLE `gap_finding`
    COMMENT = '记录四类缺口，支持回查原文与相关引用。',
    MODIFY COLUMN `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，系统自动生成。',
    MODIFY COLUMN `result_id` bigint NOT NULL COMMENT '对应的监测结果 ID。',
    MODIFY COLUMN `citation_id` bigint DEFAULT NULL COMMENT '缺口关联的同一结果下的引用 ID，可为空。',
    MODIFY COLUMN `gap_type` varchar(24) NOT NULL COMMENT '缺口类别，分别为没看见、没看懂、不相信、不是答案。',
    MODIFY COLUMN `description` text NOT NULL COMMENT '缺口描述，用于记录具体问题与判断依据。',
    MODIFY COLUMN `evidence_excerpt` text COMMENT '支持核验或缺口判断的回答原文摘录。',
    MODIFY COLUMN `created_by` bigint NOT NULL COMMENT '创建记录的账号 ID。',
    MODIFY COLUMN `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '记录创建时间。';

ALTER TABLE `metric_daily`
    COMMENT = '按企业、品牌、日期、平台、来源层和口径保存汇总值。',
    MODIFY COLUMN `enterprise_id` bigint NOT NULL COMMENT '所属企业 ID，关联企业表。',
    MODIFY COLUMN `brand_id` bigint NOT NULL COMMENT '所属品牌 ID，随企业 ID 校验归属。',
    MODIFY COLUMN `metric_date` date NOT NULL COMMENT '日指标归属的统计日期。',
    MODIFY COLUMN `platform_id` bigint NOT NULL COMMENT '所属监测平台 ID。',
    MODIFY COLUMN `source_layer` varchar(16) NOT NULL COMMENT '来源层，API 为接口采集，REAL 为真实端采集。',
    MODIFY COLUMN `rule_version` varchar(40) NOT NULL COMMENT '用于评估、汇总或生成报告的统计口径版本。',
    MODIFY COLUMN `question_count` int unsigned NOT NULL COMMENT '用于提及率、推荐率统计的有效问题数。',
    MODIFY COLUMN `mentioned_count` int unsigned NOT NULL COMMENT '有效问题中至少一次命中品牌提及的问题数。',
    MODIFY COLUMN `recommended_count` int unsigned NOT NULL COMMENT '有效问题中至少一次命中品牌推荐的问题数。',
    MODIFY COLUMN `failed_task_count` int unsigned NOT NULL COMMENT '统计范围内的失败任务数。',
    MODIFY COLUMN `no_valid_question_count` int unsigned NOT NULL COMMENT '统计范围内未取得有效样本的问题数。',
    MODIFY COLUMN `fact_checked_count` int unsigned NOT NULL COMMENT '已完成核验的事实数。',
    MODIFY COLUMN `fact_correct_count` int unsigned NOT NULL COMMENT '已确认正确的事实数。',
    MODIFY COLUMN `fact_pending_count` int unsigned NOT NULL COMMENT '待核验的事实数。',
    MODIFY COLUMN `citation_checked_count` int unsigned NOT NULL COMMENT '已完成核验的引用数。',
    MODIFY COLUMN `citation_valid_count` int unsigned NOT NULL COMMENT '已确认有效的引用数。',
    MODIFY COLUMN `citation_pending_count` int unsigned NOT NULL COMMENT '待核验的引用数。',
    MODIFY COLUMN `diagnosis_score` decimal(5,2) DEFAULT NULL COMMENT '按指定口径计算的诊断分数，范围 0–100，未生成时可为空。',
    MODIFY COLUMN `calculated_at` datetime(6) NOT NULL COMMENT '此条汇总记录的计算时间。';

ALTER TABLE `baseline_report`
    COMMENT = '记录覆盖窗口、统计快照、生成状态及受控文件。',
    MODIFY COLUMN `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键，系统自动生成。',
    MODIFY COLUMN `enterprise_id` bigint NOT NULL COMMENT '所属企业 ID，关联企业表。',
    MODIFY COLUMN `brand_id` bigint NOT NULL COMMENT '所属品牌 ID，随企业 ID 校验归属。',
    MODIFY COLUMN `window_start` datetime(6) NOT NULL COMMENT '采样或统计窗口起始时间。',
    MODIFY COLUMN `window_end` datetime(6) NOT NULL COMMENT '采样或统计窗口结束时间，晚于起始时间。',
    MODIFY COLUMN `rule_version` varchar(40) NOT NULL COMMENT '用于评估、汇总或生成报告的统计口径版本。',
    MODIFY COLUMN `coverage_snapshot` json DEFAULT NULL COMMENT '报告生成时的平台、来源层与采集覆盖快照。',
    MODIFY COLUMN `metrics_snapshot` json DEFAULT NULL COMMENT '报告在指定窗口和口径下的指标快照。',
    MODIFY COLUMN `status` varchar(16) NOT NULL DEFAULT 'PENDING' COMMENT '报告生成状态，待生成、已生成或失败。',
    MODIFY COLUMN `file_id` bigint DEFAULT NULL COMMENT '生成后的受控报告文件 ID，待生成或失败时可为空。',
    MODIFY COLUMN `created_by` bigint NOT NULL COMMENT '创建记录的账号 ID。',
    MODIFY COLUMN `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '记录创建时间。';
