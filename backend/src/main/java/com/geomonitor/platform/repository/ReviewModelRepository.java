package com.geomonitor.platform.repository;

import java.util.Optional;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.geomonitor.platform.entity.ReviewModelConfig;

@Repository
@Profile("mysql")
public class ReviewModelRepository {
    private final JdbcClient db;

    public ReviewModelRepository(JdbcClient db) { this.db = db; }

    public Optional<ReviewModelConfig> current() {
        return db.sql("SELECT * FROM review_model_config WHERE id=1").query(ReviewModelConfig.class).optional();
    }

    /** 渠道停用或改绑时立即停止派发，不能回退到另一供应商。 */
    public boolean available(long channel, String adapter) {
        return db.sql("""
                SELECT 1 FROM platform_channel c JOIN platform p ON p.id=c.platform_id
                WHERE c.id=? AND c.code='API' AND c.source_layer='API' AND c.adapter_code=?
                  AND c.enabled=1 AND p.enabled=1
                """).params(channel,adapter).query(Integer.class).optional().isPresent();
    }

    public void save(long channel, String adapter, String model, int timeout, boolean shared,
                     byte[] key, boolean enabled, long actor) {
        db.sql("""
                INSERT INTO review_model_config(id,channel_id,adapter_code,model_name,timeout_ms,
                        use_channel_key,encrypted_key,enabled,updated_by,updated_at)
                VALUES (1,?,?,?,?,?,?,?,?,NOW(6)) AS incoming
                ON DUPLICATE KEY UPDATE channel_id=incoming.channel_id,adapter_code=incoming.adapter_code,
                    model_name=incoming.model_name,timeout_ms=incoming.timeout_ms,use_channel_key=incoming.use_channel_key,
                    encrypted_key=incoming.encrypted_key,enabled=incoming.enabled,updated_by=incoming.updated_by,
                    updated_at=incoming.updated_at
                """).param(channel).param(adapter).param(model).param(timeout).param(shared).param(key)
                .param(enabled).param(actor).update();
    }

    public void disable(long actor) {
        db.sql("UPDATE review_model_config SET enabled=0,updated_by=?,updated_at=NOW(6) WHERE id=1")
                .param(actor).update();
    }

    public void reset() {
        db.sql("DELETE FROM review_model_config WHERE id=1").update();
    }
}
