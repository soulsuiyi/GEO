package com.geomonitor.account.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

import com.geomonitor.account.entity.CollectionAccount;
import com.geomonitor.account.entity.CollectionAccountBrand;
import com.geomonitor.account.entity.CollectionAccountSession;
import com.geomonitor.account.repository.projection.CollectionAttemptRow;
import com.geomonitor.account.repository.projection.CollectionChannelAvailabilityRow;
import com.geomonitor.account.repository.projection.CollectionChannelRow;
import com.geomonitor.account.repository.projection.CollectionDeviceRow;

@Repository
@Profile("mysql")
public class CollectionAccountRepository {
    // 账号详情只查询接口和业务所需的会话字段。领取令牌只在设备验证 Repository 内校验。
    private static final String SESSION_FIELDS = """
            SELECT s.id,s.enterprise_id,s.account_id,s.channel_id,s.device_id,s.session_ref,
                   s.login_status,s.verified_at,s.last_failure_code,s.disabled_at,s.probe_requested_at
            FROM collection_account_session s
            """;
    private final JdbcClient db;

    public CollectionAccountRepository(JdbcClient db) {
        this.db = db;
    }

    public List<CollectionAccount> accounts(long enterprise) {
        return db.sql("SELECT * FROM collection_account WHERE enterprise_id=? ORDER BY id DESC")
                .param(enterprise).query(CollectionAccount.class).list();
    }

    public List<CollectionAccountBrand> grants(long enterprise) {
        return db.sql("SELECT * FROM collection_account_brand WHERE enterprise_id=? ORDER BY brand_id")
                .param(enterprise).query(CollectionAccountBrand.class).list();
    }

    public List<CollectionAccountSession> confirmedSessions(long enterprise) {
        return db.sql(SESSION_FIELDS + """
                JOIN collection_device d ON d.id=s.device_id AND d.enterprise_id=s.enterprise_id
                JOIN platform_channel c ON c.id=s.channel_id AND c.device_type=d.device_type
                JOIN platform p ON p.id=c.platform_id
                WHERE s.enterprise_id=? AND s.disabled_at IS NULL AND s.login_status IN ('MANUAL_CONFIRMED','VERIFIED')
                    AND d.status='ENABLED' AND c.enabled=TRUE AND p.enabled=TRUE
                ORDER BY s.channel_id
                """).param(enterprise).query(CollectionAccountSession.class).list();
    }

    public Optional<CollectionAccount> account(long enterprise, long id) {
        return db.sql("SELECT * FROM collection_account WHERE enterprise_id=? AND id=?")
                .params(enterprise, id).query(CollectionAccount.class).optional();
    }

    public boolean platformExists(long id) {
        return db.sql("SELECT EXISTS(SELECT 1 FROM platform WHERE id=? AND enabled=TRUE)")
                .param(id).query(Boolean.class).single();
    }

    public long insertAccount(long enterprise, long platform, String alias, String masked) {
        var key = new GeneratedKeyHolder();
        db.sql("INSERT INTO collection_account(enterprise_id,platform_id,alias,masked_identifier) VALUES (?,?,?,?)")
                .param(enterprise).param(platform).param(alias).param(masked).update(key, "id");
        return key.getKey().longValue();
    }

    public void updateAccount(long enterprise, long id, String alias, String masked, String status) {
        db.sql("UPDATE collection_account SET alias=?,masked_identifier=?,status=? WHERE enterprise_id=? AND id=?")
                .param(alias).param(masked).param(status).param(enterprise).param(id).update();
    }

    public List<CollectionChannelRow> channels() {
        return db.sql("""
                SELECT c.id,p.id AS platform_id,p.name AS platform_name,c.code,c.device_type,c.adapter_code
                FROM platform_channel c JOIN platform p ON p.id=c.platform_id
                WHERE c.enabled=TRUE AND p.enabled=TRUE AND c.source_layer='REAL' AND c.device_type IS NOT NULL
                ORDER BY p.display_order,p.id,c.display_order,c.id
                """).query(CollectionChannelRow.class).list();
    }

    public List<CollectionDeviceRow> devices(long enterprise) {
        return db.sql("""
                SELECT id,device_code,device_type,status,(agent_credential_hash IS NOT NULL) AS credential_configured
                FROM collection_device WHERE enterprise_id=? ORDER BY id
                """)
                .param(enterprise).query(CollectionDeviceRow.class).list();
    }

    public long insertDevice(long enterprise, String code, String type) {
        var key = new GeneratedKeyHolder();
        db.sql("INSERT INTO collection_device(enterprise_id,device_code,device_type) VALUES (?,?,?)")
                .params(enterprise, code, type).update(key, "id");
        return key.getKey().longValue();
    }

    public List<Long> brandIds(long enterprise, long id) {
        return db.sql("SELECT * FROM collection_account_brand WHERE enterprise_id=? AND account_id=? ORDER BY brand_id")
                .params(enterprise, id).query(CollectionAccountBrand.class).list().stream()
                .map(CollectionAccountBrand::brandId).toList();
    }

    public void grantBrand(long enterprise, long id, long brand) {
        db.sql("""
                INSERT INTO collection_account_brand(enterprise_id,account_id,brand_id) VALUES (?,?,?)
                ON DUPLICATE KEY UPDATE id=id
                """).params(enterprise, id, brand).update();
    }

    public void revokeBrand(long enterprise, long id, long brand) {
        db.sql("DELETE FROM collection_account_brand WHERE enterprise_id=? AND account_id=? AND brand_id=?")
                .params(enterprise, id, brand).update();
    }

    public List<CollectionAccountSession> sessions(long enterprise, long id) {
        return db.sql(SESSION_FIELDS + """
                WHERE s.enterprise_id=? AND s.account_id=? AND s.disabled_at IS NULL ORDER BY s.id
                """).params(enterprise, id).query(CollectionAccountSession.class).list();
    }

    public Optional<CollectionAccountSession> session(long enterprise, long id, long sessionId) {
        return db.sql(SESSION_FIELDS + """
                WHERE s.enterprise_id=? AND s.account_id=? AND s.id=? AND s.disabled_at IS NULL
                """).params(enterprise, id, sessionId).query(CollectionAccountSession.class).optional();
    }

    public boolean activeReference(long enterprise, long device, String reference) {
        return db.sql("""
                SELECT EXISTS(SELECT 1 FROM collection_account_session
                WHERE enterprise_id=? AND device_id=? AND session_ref=? AND disabled_at IS NULL)
                """).params(enterprise, device, reference).query(Boolean.class).single();
    }

    public void bind(long enterprise, long account, long channel, long device, String reference) {
        // 已解绑的组合可重绑并重新验证。有效绑定只能先解绑，防止覆盖正在使用的会话。
        int restored = db.sql("""
                UPDATE collection_account_session
                SET session_ref=?, login_status='PENDING', verified_at=NULL, last_failure_code=NULL, disabled_at=NULL
                WHERE enterprise_id=? AND account_id=? AND channel_id=? AND device_id=? AND disabled_at IS NOT NULL
                """).params(reference, enterprise, account, channel, device).update();
        if (restored == 0) {
            db.sql("""
                    INSERT INTO collection_account_session(enterprise_id,account_id,channel_id,device_id,session_ref)
                    VALUES (?,?,?,?,?)
                    """).params(enterprise, account, channel, device, reference).update();
        }
    }

    public void updateLogin(long enterprise, long account, long session, String status, String reason, boolean confirmed) {
        db.sql("""
                UPDATE collection_account_session
                SET login_status=?, last_failure_code=?, verified_at=IF(?,CURRENT_TIMESTAMP(6),verified_at),
                    probe_requested_at=NULL, probe_token=NULL
                WHERE enterprise_id=? AND account_id=? AND id=? AND disabled_at IS NULL
                """).param(status).param(reason).param(confirmed).param(enterprise).param(account).param(session).update();
    }

    public void unbind(long enterprise, long account, long session) {
        db.sql("""
                UPDATE collection_account_session SET disabled_at=CURRENT_TIMESTAMP(6),
                    probe_requested_at=NULL, probe_token=NULL
                WHERE enterprise_id=? AND account_id=? AND id=? AND disabled_at IS NULL
                """).params(enterprise, account, session).update();
    }

    public List<CollectionAttemptRow> attempts(long enterprise, long account) {
        return db.sql("""
                SELECT m.id,t.batch_id,t.id AS task_id,t.brand_id,b.name AS brand_name,c.code AS channel_code,
                       d.device_code,m.status,m.error_code,m.diagnostic_code,m.started_at
                FROM monitor_attempt m
                JOIN monitor_task t ON t.id=m.task_id
                JOIN brand b ON b.id=t.brand_id AND b.enterprise_id=t.enterprise_id
                JOIN platform_channel c ON c.id=t.channel_id
                JOIN collection_device d ON d.id=m.device_id AND d.enterprise_id=t.enterprise_id
                WHERE t.enterprise_id=? AND m.collection_account_id=?
                ORDER BY m.id DESC LIMIT 50
                """).params(enterprise, account).query(CollectionAttemptRow.class).list();
    }

    public List<CollectionChannelAvailabilityRow> availability(long enterprise, long brand) {
        // 仅返回渠道级摘要，品牌运营成员无法读取具体账号和会话。
        return db.sql("""
                SELECT c.id AS channel_id,p.id AS platform_id,p.name AS platform_name,p.code AS platform_code,
                       c.code AS channel_code,
                       CASE WHEN c.adapter_code IS NULL THEN 'NO_ADAPTER' ELSE COALESCE((
                           SELECT s.login_status FROM collection_account_brand g
                           JOIN collection_account a ON a.id=g.account_id AND a.enterprise_id=g.enterprise_id
                           JOIN collection_account_session s ON s.account_id=a.id AND s.enterprise_id=a.enterprise_id
                           JOIN collection_device d ON d.id=s.device_id AND d.enterprise_id=s.enterprise_id
                           WHERE g.enterprise_id=? AND g.brand_id=? AND a.status='ACTIVE' AND a.platform_id=p.id
                               AND s.channel_id=c.id AND s.disabled_at IS NULL
                               AND s.login_status IN ('MANUAL_CONFIRMED','VERIFIED')
                               AND d.status='ENABLED' AND d.device_type=c.device_type AND d.agent_credential_hash IS NOT NULL
                           ORDER BY s.login_status='VERIFIED' DESC LIMIT 1
                       ), 'NO_CONFIRMED_SESSION') END AS status,c.adapter_code
                FROM platform_channel c JOIN platform p ON p.id=c.platform_id
                WHERE c.enabled=TRUE AND p.enabled=TRUE AND c.source_layer='REAL' AND c.device_type IS NOT NULL
                ORDER BY p.display_order,p.id,c.display_order,c.id
                """).params(enterprise, brand).query(CollectionChannelAvailabilityRow.class).list();
    }
}
