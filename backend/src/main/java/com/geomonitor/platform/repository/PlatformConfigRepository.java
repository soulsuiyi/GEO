package com.geomonitor.platform.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

import com.geomonitor.platform.entity.CollectionPlatform;
import com.geomonitor.platform.entity.ConfiguredChannel;

@Repository
@Profile("mysql")
public class PlatformConfigRepository {
    private static final String PLATFORM = "SELECT id,code,name,enabled,display_order,api_next_at FROM platform";
    private static final String CHANNEL = """
            SELECT id,platform_id,code,source_layer,device_type,enabled,display_order,adapter_code,
                   api_timeout_ms,api_retries,api_concurrency,api_interval_ms FROM platform_channel
            """;
    private final JdbcClient db;

    public PlatformConfigRepository(JdbcClient db) { this.db = db; }

    public List<CollectionPlatform> platforms() {
        return db.sql(PLATFORM + " ORDER BY display_order,id").query(CollectionPlatform.class).list();
    }

    public List<ConfiguredChannel> channels() {
        return db.sql(CHANNEL + " ORDER BY display_order,id").query(ConfiguredChannel.class).list();
    }

    public Optional<CollectionPlatform> lockPlatform(long id) {
        return db.sql(PLATFORM + " WHERE id=? FOR UPDATE").param(id).query(CollectionPlatform.class).optional();
    }

    public Optional<ConfiguredChannel> lockChannel(long platformId, long id) {
        return db.sql(CHANNEL + " WHERE platform_id=? AND id=? FOR UPDATE").params(platformId,id)
                .query(ConfiguredChannel.class).optional();
    }

    public Optional<ConfiguredChannel> channel(long platformId, long id) {
        return db.sql(CHANNEL + " WHERE platform_id=? AND id=?").params(platformId,id)
                .query(ConfiguredChannel.class).optional();
    }

    public long createPlatform(String code, String name, boolean enabled, int order) {
        var key = new GeneratedKeyHolder();
        db.sql("INSERT INTO platform(code,name,enabled,display_order) VALUES (?,?,?,?)")
                .params(code,name,enabled,order).update(key,"id");
        return key.getKey().longValue();
    }

    public void updatePlatform(long id, String name, boolean enabled, int order) {
        db.sql("UPDATE platform SET name=?,enabled=?,display_order=? WHERE id=?").params(name,enabled,order,id).update();
    }

    public long createChannel(long platformId, String code, String layer, String device, boolean enabled,
                              int order, String adapter) {
        var key = new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO platform_channel(platform_id,code,source_layer,device_type,enabled,display_order,adapter_code)
                VALUES (:platform,:code,:layer,:device,:enabled,:displayOrder,:adapter)
                """).param("platform",platformId).param("code",code).param("layer",layer).param("device",device)
                .param("enabled",enabled).param("displayOrder",order).param("adapter",adapter).update(key,"id");
        return key.getKey().longValue();
    }

    public void updateApiSettings(long id, Integer timeout, Integer retries, Integer concurrency, Integer interval) {
        db.sql("""
                UPDATE platform_channel SET api_timeout_ms=?,api_retries=?,api_concurrency=?,api_interval_ms=?
                WHERE id=? AND code='API'
                """).param(timeout).param(retries).param(concurrency).param(interval).param(id).update();
    }

    public void updateChannel(long id, boolean enabled, int order, String adapter) {
        db.sql("UPDATE platform_channel SET enabled=:enabled,display_order=:displayOrder,adapter_code=:adapter WHERE id=:id")
                .param("enabled",enabled).param("displayOrder",order).param("adapter",adapter).param("id",id).update();
    }

    /** 改绑后的待执行任务保留原实现快照和停止原因。 */
    public void cancelPreviousTasks(long channelId) {
        db.sql("""
                UPDATE monitor_task SET status='CANCELLED',outcome_code='CHANNEL_REBOUND',
                    completed_at=CURRENT_TIMESTAMP(6),next_retry_at=NULL
                WHERE channel_id=? AND adapter_code IS NOT NULL AND status IN ('PENDING','RETRY_WAIT','PAUSED')
                """).param(channelId).update();
    }
}
