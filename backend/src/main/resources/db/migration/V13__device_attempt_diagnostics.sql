ALTER TABLE monitor_attempt
    ADD COLUMN diagnostic_code VARCHAR(64) NULL COMMENT '设备上报的补充诊断码，独立于执行结果编码，禁止存放原始异常或敏感内容';
