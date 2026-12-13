package com.geomonitor.platform.repository;

import java.util.Optional;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.geomonitor.platform.entity.ChannelApiKey;

@Repository
@Profile("mysql")
public class ChannelApiKeyRepository {
    private final JdbcClient db;

    public ChannelApiKeyRepository(JdbcClient db) {
        this.db = db;
    }

    public Optional<ChannelApiKey> find(long channel) {
        return db.sql("SELECT channel_id,adapter_code,encrypted_key FROM channel_api_key WHERE channel_id=?")
                .param(channel).query(ChannelApiKey.class).optional();
    }

    public void save(long channel, String adapter, byte[] encrypted) {
        db.sql("""
                INSERT INTO channel_api_key(channel_id,adapter_code,encrypted_key)
                VALUES (:channel,:adapter,:encrypted) AS input
                ON DUPLICATE KEY UPDATE adapter_code=input.adapter_code,encrypted_key=input.encrypted_key
                """).param("channel",channel).param("adapter",adapter).param("encrypted",encrypted).update();
    }
}
