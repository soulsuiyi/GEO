ALTER TABLE monitor_citation
    ADD COLUMN origin VARCHAR(32) NULL COMMENT '引用来源，API_STRUCTURED 为 API 字段，MODEL_TEXT 为模型正文，DEVICE_PAGE 为设备页面，MANUAL 为人工登记，SIMULATED 为模拟；空为历史来源未记录';
