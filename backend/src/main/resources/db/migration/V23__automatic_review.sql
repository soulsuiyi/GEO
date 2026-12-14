CREATE TABLE brand_auto_review (
    brand_id BIGINT NOT NULL COMMENT '启用自动核验的品牌编号',
    enterprise_id BIGINT NOT NULL COMMENT '品牌所属企业编号',
    authorized_by BIGINT NOT NULL COMMENT '授权企业管理员的用户编号',
    authorized_at DATETIME(6) NOT NULL COMMENT '授权时间（北京时间）',
    PRIMARY KEY (brand_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='品牌自动核验授权';

CREATE TABLE auto_review_task (
    result_id BIGINT NOT NULL COMMENT '回答编号，每条回答最多一个任务',
    enterprise_id BIGINT NOT NULL COMMENT '回答所属企业编号',
    brand_id BIGINT NOT NULL COMMENT '回答所属品牌编号',
    report_id BIGINT NOT NULL COMMENT '回答所属采集报告编号',
    authorized_by BIGINT NOT NULL COMMENT '任务创建时的授权管理员编号',
    status VARCHAR(16) NOT NULL COMMENT '任务状态，PENDING 待处理、RUNNING 运行中、RETRY_WAIT 等待重试、SUCCEEDED 成功、FAILED 失败、SKIPPED 跳过',
    attempts INT NOT NULL COMMENT '已领取次数，含首次和超时回收前的领取',
    due_at DATETIME(6) NOT NULL COMMENT '下一次可领取时间，运行中表示租约截止时间（北京时间）',
    lease_id CHAR(36) NULL COMMENT '本次领取令牌，仅运行中有值',
    last_error VARCHAR(64) NULL COMMENT '最近一次异常或跳过原因编码，不保存模型正文',
    created_at DATETIME(6) NOT NULL COMMENT '任务创建时间（北京时间）',
    updated_at DATETIME(6) NOT NULL COMMENT '最近状态变更时间（北京时间）',
    PRIMARY KEY (result_id),
    KEY ix_auto_review_due (status,due_at,result_id),
    KEY ix_auto_review_report (enterprise_id,brand_id,report_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='真实 API 回答异步核验任务';
