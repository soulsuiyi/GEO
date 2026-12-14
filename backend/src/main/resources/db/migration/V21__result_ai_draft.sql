-- 独立保存模型建议，人工核验及原始证据不受模型调用影响。
CREATE TABLE result_ai_draft (
    result_id BIGINT NOT NULL COMMENT '采集回答编号，每条回答最多一份模型建议',
    enterprise_id BIGINT NOT NULL COMMENT '回答所属企业编号',
    brand_id BIGINT NOT NULL COMMENT '回答所属品牌编号',
    request_id CHAR(36) NOT NULL COMMENT '本轮分析请求标识，防止迟到响应覆盖新请求',
    suggestion JSON NULL COMMENT '模型、品牌、判定及证据建议，生成期间为空',
    created_by BIGINT NOT NULL COMMENT '发起分析的企业成员用户编号',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '分析请求发起时间（北京时间）',
    PRIMARY KEY (result_id),
    KEY ix_draft_brand (enterprise_id,brand_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='真实 API 回答的 AI 核验建议';
