ALTER TABLE platform ADD COLUMN display_order INT NOT NULL DEFAULT 0 COMMENT '平台显示顺序，数值小的优先';
ALTER TABLE platform_channel
    ADD COLUMN display_order INT NOT NULL DEFAULT 0 COMMENT '同平台渠道显示顺序，数值小的优先',
    ADD COLUMN adapter_code VARCHAR(64) NULL COMMENT '注册的自动采集实现编码，空表示无自动实现';
ALTER TABLE monitor_task ADD COLUMN adapter_code VARCHAR(64) NULL COMMENT '建单时的采集实现编码快照';

UPDATE platform_channel c JOIN platform p ON p.id=c.platform_id
SET c.display_order=CASE c.code
    WHEN 'API' THEN 10 WHEN 'WEB' THEN 20 WHEN 'APP_ANDROID' THEN 30
    WHEN 'APP_IOS' THEN 40 WHEN 'DESKTOP_WINDOWS' THEN 50 ELSE 60 END,
    c.adapter_code=CASE
        WHEN c.source_layer='API' AND p.code IN ('DEEPSEEK','QWEN') THEN CONCAT(p.code,'_API')
        WHEN c.device_type IS NOT NULL AND p.code='DEEPSEEK' AND c.code IN ('WEB','APP_ANDROID','APP_IOS')
            THEN CONCAT('DEEPSEEK_',c.code)
        WHEN c.device_type='PC' AND c.code='DESKTOP_WINDOWS' THEN 'WINDOWS_UI_AUTOMATION'
        ELSE NULL END;

UPDATE monitor_task t JOIN monitor_batch b ON b.id=t.batch_id AND b.enterprise_id=t.enterprise_id AND b.brand_id=t.brand_id
JOIN platform_channel c ON c.id=t.channel_id
SET t.adapter_code=c.adapter_code
WHERE b.platform_snapshot->>'$.mode' IN ('REAL_DEVICE','API') AND c.adapter_code IS NOT NULL;
