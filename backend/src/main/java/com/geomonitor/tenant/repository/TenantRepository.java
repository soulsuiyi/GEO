package com.geomonitor.tenant.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

import com.geomonitor.brand.entity.Brand;
import com.geomonitor.tenant.entity.Enterprise;
import com.geomonitor.tenant.repository.projection.EnterpriseMemberRow;

@Repository
@Profile("mysql")
public class TenantRepository {
    private final JdbcClient db;

    public TenantRepository(JdbcClient db) {
        this.db = db;
    }

    public List<Enterprise> enterprises() {
        return db.sql("SELECT id, code, name, status FROM enterprise ORDER BY id")
                .query(Enterprise.class).list();
    }

    public long insertEnterprise(String code, String name) {
        var key = new GeneratedKeyHolder();
        db.sql("INSERT INTO enterprise(code,name) VALUES (?,?)").params(code, name).update(key, "id");
        return key.getKey().longValue();
    }

    public int updateEnterpriseStatus(long id, String status) {
        return db.sql("UPDATE enterprise SET status = ? WHERE id = ?").params(status, id).update();
    }

    public void revokeEnterpriseSessions(long id) {
        db.sql("UPDATE auth_session SET revoked_at=CURRENT_TIMESTAMP(6) WHERE enterprise_id=? AND revoked_at IS NULL")
                    .param(id).update();
    }

    public List<EnterpriseMemberRow> members(long enterpriseId) {
        return db.sql("""
                SELECT u.id, u.login_name, m.role, m.status FROM enterprise_member m
                JOIN sys_user u ON u.id=m.user_id WHERE m.enterprise_id=? ORDER BY u.id
                """).param(enterpriseId).query(EnterpriseMemberRow.class).list();
    }

    public Optional<Long> activeUserId(String login) {
        return db.sql("SELECT id FROM sys_user WHERE login_name=? AND status='ACTIVE' AND platform_role='NONE'")
                .param(login).query(Long.class).optional();
    }

    public Optional<String> memberRole(long enterprise, long id) {
        return db.sql("SELECT role FROM enterprise_member WHERE enterprise_id=? AND user_id=?")
                .params(enterprise, id).query(String.class).optional();
    }

    public long countOtherAdmins(long enterprise, long id) {
        return db.sql("""
                    SELECT COUNT(*) FROM enterprise_member
                    WHERE enterprise_id=? AND user_id<>? AND role='ENTERPRISE_ADMIN' AND status='ACTIVE'
                    """).params(enterprise, id).query(Long.class).single();
    }

    public void updateMember(long enterprise, long id, String role, String status) {
        db.sql("UPDATE enterprise_member SET role=?,status=? WHERE enterprise_id=? AND user_id=?")
                .params(role, status, enterprise, id).update();
    }

    public void revokeMemberSessions(long enterprise, long id) {
        db.sql("""
                    UPDATE auth_session SET revoked_at=CURRENT_TIMESTAMP(6)
                    WHERE enterprise_id=? AND user_id=? AND revoked_at IS NULL
                    """).params(enterprise, id).update();
    }

    public List<Brand> brands(long enterpriseId) {
        return db.sql("""
                SELECT id,code,name,status,domain,main_business,main_region FROM brand WHERE enterprise_id=? ORDER BY id
                """).param(enterpriseId).query(Brand.class).list();
    }

    public Optional<Brand> brand(long enterpriseId, long brandId) {
        return db.sql("SELECT id,code,name,status,domain,main_business,main_region FROM brand WHERE enterprise_id=? AND id=?")
                .params(enterpriseId, brandId).query(Brand.class).optional();
    }

    public long insertBrand(long enterpriseId, String code, String name, String domain, String mainBusiness, String mainRegion) {
        var key = new GeneratedKeyHolder();
        db.sql("INSERT INTO brand(enterprise_id,code,name,domain,main_business,main_region) VALUES (?,?,?,?,?,?)")
                    .param(enterpriseId).param(code).param(name)
                    .param(domain).param(mainBusiness).param(mainRegion)
                    .update(key, "id");
        return key.getKey().longValue();
    }

    public void updateBrand(long enterpriseId, long id, String name, String status, String domain, String mainBusiness, String mainRegion) {
        db.sql("UPDATE brand SET name=?,status=?,domain=?,main_business=?,main_region=? WHERE enterprise_id=? AND id=?")
                .param(name).param(status).param(domain)
                .param(mainBusiness)
                .param(mainRegion)
                .param(enterpriseId).param(id).update();
    }

    public long countPlatformAdmins() {
        return db.sql("SELECT COUNT(*) FROM sys_user WHERE platform_role='PLATFORM_ADMIN'")
                .query(Long.class).single();
    }

    public long insertUser(String login, String passwordHash, String platformRole) {
        var key = new GeneratedKeyHolder();
        db.sql("INSERT INTO sys_user(login_name,password_hash,platform_role) VALUES (?,?,?)")
                    .params(login, passwordHash, platformRole).update(key, "id");
        return key.getKey().longValue();
    }

    public void insertMembership(long enterprise, long id, String role) {
        db.sql("INSERT INTO enterprise_member(enterprise_id,user_id,role) VALUES (?,?,?)")
                .params(enterprise, id, role).update();
    }

    public Optional<Long> activeMember(long enterpriseId, long userId, String role) {
        return db.sql("SELECT user_id FROM enterprise_member WHERE enterprise_id=? AND user_id=? AND role=? AND status='ACTIVE'")
                .params(enterpriseId, userId, role).query(Long.class).optional();
    }

    public Optional<Long> lockActiveEnterprise(long enterpriseId) {
        return db.sql("SELECT id FROM enterprise WHERE id=? AND status='ACTIVE' FOR UPDATE")
                .param(enterpriseId).query(Long.class).optional();
    }

    public void audit(Long enterprise, Long brand, long userId, String action, String type, long target, String traceId) {
        db.sql("""
                INSERT INTO operation_audit(enterprise_id,brand_id,actor_user_id,action,object_type,object_id,outcome,trace_id)
                VALUES (:enterprise,:brand,:actor,:action,:type,:target,'SUCCESS',:trace)
                """).param("enterprise",enterprise).param("brand",brand).param("actor",userId)
                .param("action",action).param("type",type).param("target",target)
                .param("trace", traceId).update();
    }
}
