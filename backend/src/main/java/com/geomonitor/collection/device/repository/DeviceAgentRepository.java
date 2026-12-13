package com.geomonitor.collection.device.repository;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.geomonitor.collection.device.repository.projection.DeviceLoginProbeRow;

@Repository
@Profile("mysql")
public class DeviceAgentRepository {
    private static final String PROBE_SESSIONS = """
            FROM collection_account_session s
            JOIN collection_account a ON a.id=s.account_id AND a.enterprise_id=s.enterprise_id AND a.status='ACTIVE'
            JOIN collection_device d ON d.id=s.device_id AND d.enterprise_id=s.enterprise_id AND d.status='ENABLED'
            JOIN platform_channel c ON c.id=s.channel_id AND c.platform_id=a.platform_id
                AND c.device_type=d.device_type AND c.source_layer='REAL' AND c.enabled=TRUE
            JOIN platform p ON p.id=c.platform_id AND p.enabled=TRUE
            WHERE s.enterprise_id=:enterprise AND s.device_id=:device AND s.disabled_at IS NULL
            """;
    private static final String PROBE_FIELDS = """
            SELECT s.id AS session_id,s.account_id,p.code AS platform_code,c.code AS channel_code,s.session_ref
            """;
    private final JdbcClient db;

    public DeviceAgentRepository(JdbcClient db) {
        this.db = db;
    }

    public boolean storeCredential(long enterprise, long device, byte[] hash) {
        return db.sql("""
                UPDATE collection_device SET agent_credential_hash=:hash
                WHERE enterprise_id=:enterprise AND id=:device AND (:hash IS NULL OR status='ENABLED')
                """).param("hash", hash).param("enterprise", enterprise).param("device", device).update() == 1;
    }

    public Optional<Long> enterpriseForCredential(long device, byte[] hash) {
        return db.sql("""
                SELECT enterprise_id FROM collection_device
                WHERE id=:device AND agent_credential_hash=:hash AND status='ENABLED' AND enterprise_id IS NOT NULL
                """).param("device", device).param("hash", hash).query(Long.class).optional();
    }

    public boolean requestProbe(long enterprise, long account, long session) {
        return db.sql("""
                UPDATE collection_account_session s
                JOIN collection_account a ON a.id=s.account_id AND a.enterprise_id=s.enterprise_id AND a.status='ACTIVE'
                JOIN collection_device d ON d.id=s.device_id AND d.enterprise_id=s.enterprise_id AND d.status='ENABLED'
                JOIN platform_channel c ON c.id=s.channel_id AND c.platform_id=a.platform_id
                    AND c.device_type=d.device_type AND c.source_layer='REAL' AND c.enabled=TRUE AND c.adapter_code IS NOT NULL
                JOIN platform p ON p.id=c.platform_id AND p.enabled=TRUE
                SET s.probe_requested_at=CURRENT_TIMESTAMP(6),s.probe_token=NULL
                WHERE s.enterprise_id=? AND s.account_id=? AND s.id=? AND s.disabled_at IS NULL
                    AND d.agent_credential_hash IS NOT NULL
                    AND (s.probe_token IS NULL OR NOT (d.lease_token <=> s.probe_token)
                        OR COALESCE(d.lease_expires_at,CURRENT_TIMESTAMP(6))<=CURRENT_TIMESTAMP(6))
                """).params(enterprise, account, session).update() == 1;
    }

    public Optional<DeviceLoginProbeRow> pendingProbe(long enterprise, long device, String platform,
                                                      String channel, String sessionRef, String adapterCode) {
        return db.sql(PROBE_FIELDS + PROBE_SESSIONS + """
                AND s.probe_requested_at>=TIMESTAMPADD(MINUTE,-15,CURRENT_TIMESTAMP(6))
                AND (d.lease_expires_at IS NULL OR d.lease_expires_at<=CURRENT_TIMESTAMP(6))
                AND (:platform IS NULL OR p.code=:platform) AND (:channel IS NULL OR c.code=:channel)
                AND c.adapter_code IS NOT NULL AND (:adapter IS NULL OR c.adapter_code=:adapter)
                AND (:ref IS NULL OR s.session_ref=:ref)
                ORDER BY s.probe_requested_at,s.id LIMIT 1
                """).param("enterprise", enterprise).param("device", device).param("platform", platform)
                .param("channel", channel).param("ref", sessionRef).param("adapter", adapterCode)
                .query(DeviceLoginProbeRow.class).optional();
    }

    /** 验证和采集使用同一设备租约，避免同一终端同时打开两个会话。 */
    public LocalDateTime claimProbe(long enterprise, long device, long session, String token) {
        db.sql("""
                UPDATE collection_device SET lease_token=UUID_TO_BIN(?),
                    lease_expires_at=TIMESTAMPADD(SECOND,120,CURRENT_TIMESTAMP(6))
                WHERE enterprise_id=? AND id=?
                """).params(token, enterprise, device).update();
        db.sql("""
                UPDATE collection_account_session SET probe_token=UUID_TO_BIN(?)
                WHERE enterprise_id=? AND id=? AND device_id=?
                """).params(token, enterprise, session, device).update();
        return db.sql("SELECT lease_expires_at FROM collection_device WHERE enterprise_id=? AND id=?")
                .params(enterprise, device).query(LocalDateTime.class).single();
    }

    public Optional<DeviceLoginProbeRow> activeProbe(long enterprise, long device, long session, String token) {
        return db.sql(PROBE_FIELDS + PROBE_SESSIONS + """
                AND s.id=:session AND s.probe_token=UUID_TO_BIN(:token)
                AND d.lease_token=s.probe_token AND d.lease_expires_at>CURRENT_TIMESTAMP(6)
                """).param("enterprise", enterprise).param("device", device).param("session", session)
                .param("token", token).query(DeviceLoginProbeRow.class).optional();
    }

    public void failProbe(long enterprise, long session, String diagnostic) {
        db.sql("""
                UPDATE collection_account_session SET last_failure_code=?,
                    probe_requested_at=NULL,probe_token=NULL
                WHERE enterprise_id=? AND id=?
                """).params(diagnostic, enterprise, session).update();
    }

    public void releaseDevice(long enterprise, long device, String token) {
        db.sql("""
                UPDATE collection_device SET lease_token=NULL,lease_expires_at=NULL
                WHERE enterprise_id=? AND id=? AND lease_token=UUID_TO_BIN(?)
                """).params(enterprise, device, token).update();
    }

    /** 使用当前读重新验证凭据，避免在等待企业锁时保留旧的事务快照。 */
    public boolean lockCredential(long enterprise, long device, byte[] hash) {
        return db.sql("""
                SELECT id FROM collection_device
                WHERE enterprise_id=:enterprise AND id=:device AND status='ENABLED' AND agent_credential_hash=:hash
                FOR UPDATE
                """).param("enterprise", enterprise).param("device", device).param("hash", hash)
                .query(Long.class).optional().isPresent();
    }
}
