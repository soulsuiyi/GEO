package com.geomonitor.service;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.geomonitor.service.AuthService.Viewer;

@Service
@Profile("mysql")
public class TenantService {
    private final JdbcClient db;
    private final PasswordEncoder passwords;

    public TenantService(JdbcClient db, PasswordEncoder passwords) {
        this.db = db;
        this.passwords = passwords;
    }

    public List<NamedResource> enterprises(Viewer actor) {
        requirePlatform(actor);
        return db.sql("SELECT id, code, name, status FROM enterprise ORDER BY id")
                .query(NamedResource.class).list();
    }

    @Transactional
    public NamedResource createEnterprise(Viewer actor, EnterpriseInput input) {
        requirePlatform(actor);
        String code = code(input.code());
        String name = AuthService.required(input.name(), 150, "请输入企业名称");
        long id;
        try {
            var key = new GeneratedKeyHolder();
            db.sql("INSERT INTO enterprise(code,name) VALUES (?,?)").params(code, name).update(key, "id");
            id = key.getKey().longValue();
        } catch (DuplicateKeyException e) {
            throw conflict("企业编码已存在");
        }
        long admin = createUser(input.loginName(), input.password(), "NONE");
        insertMembership(id, admin, "ENTERPRISE_ADMIN");
        audit(actor, id, null, "CREATE", "ENTERPRISE", id);
        return new NamedResource(id, code, name, "ACTIVE");
    }

    @Transactional
    public void enterpriseStatus(Viewer actor, long id, String status) {
        requirePlatform(actor);
        requireStatus(status);
        if (db.sql("UPDATE enterprise SET status = ? WHERE id = ?").params(status, id).update() == 0) {
            throw notFound();
        }
        if ("DISABLED".equals(status)) {
            db.sql("UPDATE auth_session SET revoked_at=UTC_TIMESTAMP(6) WHERE enterprise_id=? AND revoked_at IS NULL")
                    .param(id).update();
        }
        audit(actor, id, null, "STATUS", "ENTERPRISE", id);
    }

    public List<Member> members(Viewer actor) {
        requireEnterpriseAdmin(actor);
        return db.sql("""
                SELECT u.id, u.login_name, m.role, m.status FROM enterprise_member m
                JOIN sys_user u ON u.id=m.user_id WHERE m.enterprise_id=? ORDER BY u.id
                """).param(actor.enterpriseId()).query(Member.class).list();
    }

    @Transactional
    public Member createMember(Viewer actor, MemberInput input) {
        requireEnterpriseAdmin(actor);
        String role = memberRole(input.role());
        lockEnterprise(actor);
        String login = AuthService.required(input.loginName(), 128, "请输入登录账号");
        long id = createUser(login, input.password(), "NONE");
        insertMembership(actor.enterpriseId(), id, role);
        audit(actor, actor.enterpriseId(), null, "CREATE", "MEMBER", id);
        return new Member(id, login, role, "ACTIVE");
    }

    @Transactional
    public Member addExistingMember(Viewer actor, long enterpriseId, ExistingMemberInput input) {
        requirePlatform(actor);
        lockActiveEnterprise(enterpriseId);
        String role = memberRole(input.role());
        String login = AuthService.required(input.loginName(), 128, "请输入登录账号");
        long id = db.sql("SELECT id FROM sys_user WHERE login_name=? AND status='ACTIVE' AND platform_role='NONE'")
                .param(login).query(Long.class).optional().orElseThrow(TenantService::notFound);
        try {
            insertMembership(enterpriseId, id, role);
        } catch (DuplicateKeyException e) {
            throw conflict("该账号已经是本企业成员");
        }
        audit(actor, enterpriseId, null, "ADD", "MEMBER", id);
        return new Member(id, login, role, "ACTIVE");
    }

    @Transactional
    public void changeMember(Viewer actor, long id, MemberChange input) {
        requireEnterpriseAdmin(actor);
        String role = memberRole(input.role());
        String status = requireStatus(input.status());
        if (actor.userId() == id) {
            throw conflict("不能修改自己的企业角色或状态");
        }
        long enterprise = actor.enterpriseId();
        lockEnterprise(actor);
        String previous = db.sql("SELECT role FROM enterprise_member WHERE enterprise_id=? AND user_id=?")
                .params(enterprise, id).query(String.class).optional().orElseThrow(TenantService::notFound);
        if ("ENTERPRISE_ADMIN".equals(previous) && (!role.equals(previous) || !"ACTIVE".equals(status))) {
            long others = db.sql("""
                    SELECT COUNT(*) FROM enterprise_member
                    WHERE enterprise_id=? AND user_id<>? AND role='ENTERPRISE_ADMIN' AND status='ACTIVE'
                    """).params(enterprise, id).query(Long.class).single();
            if (others == 0) {
                throw conflict("企业须保留至少一名启用的管理员");
            }
        }
        db.sql("UPDATE enterprise_member SET role=?,status=? WHERE enterprise_id=? AND user_id=?")
                .params(role, status, enterprise, id).update();
        if ("DISABLED".equals(status)) {
            db.sql("""
                    UPDATE auth_session SET revoked_at=UTC_TIMESTAMP(6)
                    WHERE enterprise_id=? AND user_id=? AND revoked_at IS NULL
                    """).params(enterprise, id).update();
        }
        audit(actor, enterprise, null, "UPDATE", "MEMBER", id);
    }

    public List<Brand> brands(Viewer actor) {
        requireEnterprise(actor);
        return db.sql("""
                SELECT id,code,name,status,domain,main_business,main_region FROM brand WHERE enterprise_id=? ORDER BY id
                """).param(actor.enterpriseId()).query(Brand.class).list();
    }

    public Brand brand(Viewer actor, long brandId) {
        requireEnterprise(actor);
        return db.sql("SELECT id,code,name,status,domain,main_business,main_region FROM brand WHERE enterprise_id=? AND id=?")
                .params(actor.enterpriseId(), brandId).query(Brand.class).optional()
                .orElseThrow(TenantService::notFound);
    }

    @Transactional
    public Brand createBrand(Viewer actor, BrandInput input) {
        requireBrandWriter(actor);
        lockEnterprise(actor);
        String code = code(input.code());
        String name = AuthService.required(input.name(), 150, "请输入品牌名称");
        try {
            var key = new GeneratedKeyHolder();
            db.sql("INSERT INTO brand(enterprise_id,code,name,domain,main_business,main_region) VALUES (?,?,?,?,?,?)")
                    .param(actor.enterpriseId()).param(code).param(name)
                    .param(optional(input.domain(),253)).param(optional(input.mainBusiness(),300)).param(optional(input.mainRegion(),150))
                    .update(key, "id");
            long id = key.getKey().longValue();
            audit(actor, actor.enterpriseId(), id, "CREATE", "BRAND", id);
            return brand(actor,id);
        } catch (DuplicateKeyException e) {
            throw conflict("本企业的品牌编码已存在");
        }
    }

    @Transactional
    public Brand changeBrand(Viewer actor, long id, BrandChange input) {
        requireBrandWriter(actor);
        lockEnterprise(actor);
        Brand existing = brand(actor, id);
        String name = AuthService.required(input.name(), 150, "请输入品牌名称");
        String status = requireStatus(input.status());
        db.sql("UPDATE brand SET name=?,status=?,domain=?,main_business=?,main_region=? WHERE enterprise_id=? AND id=?")
                .param(name).param(status).param(input.domain()==null?existing.domain():optional(input.domain(),253))
                .param(input.mainBusiness()==null?existing.mainBusiness():optional(input.mainBusiness(),300))
                .param(input.mainRegion()==null?existing.mainRegion():optional(input.mainRegion(),150))
                .param(actor.enterpriseId()).param(id).update();
        audit(actor, actor.enterpriseId(), id, "UPDATE", "BRAND", id);
        return brand(actor,id);
    }

    @Transactional
    public void bootstrap(String login, String password) {
        if (login.isBlank() && password.isBlank()) {
            return;
        }
        long count = db.sql("SELECT COUNT(*) FROM sys_user WHERE platform_role='PLATFORM_ADMIN'")
                .query(Long.class).single();
        if (count == 0) {
            createUser(login, password, "PLATFORM_ADMIN");
        }
    }

    private long createUser(String rawLogin, String password, String platformRole) {
        String login = AuthService.required(rawLogin, 128, "请输入登录账号");
        if (password == null || password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "密码至少 12 个字符，UTF-8 不超过 72 字节");
        }
        try {
            var key = new GeneratedKeyHolder();
            db.sql("INSERT INTO sys_user(login_name,password_hash,platform_role) VALUES (?,?,?)")
                    .params(login, passwords.encode(password), platformRole).update(key, "id");
            return key.getKey().longValue();
        } catch (DuplicateKeyException e) {
            throw conflict("登录账号已存在");
        }
    }

    private void insertMembership(long enterprise, long id, String role) {
        db.sql("INSERT INTO enterprise_member(enterprise_id,user_id,role) VALUES (?,?,?)")
                .params(enterprise, id, role).update();
    }

    private void lockEnterprise(Viewer actor) {
        lockActiveEnterprise(actor.enterpriseId());
        db.sql("SELECT user_id FROM enterprise_member WHERE enterprise_id=? AND user_id=? AND role=? AND status='ACTIVE'")
                .params(actor.enterpriseId(), actor.userId(), actor.role()).query(Long.class).optional()
                .orElseThrow(AuthService::forbidden);
    }

    private void lockActiveEnterprise(long enterpriseId) {
        db.sql("SELECT id FROM enterprise WHERE id=? AND status='ACTIVE' FOR UPDATE")
                .param(enterpriseId).query(Long.class).optional().orElseThrow(AuthService::forbidden);
    }

    private void audit(Viewer actor, long enterprise, Long brand, String action, String type, long target) {
        db.sql("""
                INSERT INTO operation_audit(enterprise_id,brand_id,actor_user_id,action,object_type,object_id,outcome,trace_id)
                VALUES (:enterprise,:brand,:actor,:action,:type,:target,'SUCCESS',:trace)
                """).param("enterprise",enterprise).param("brand",brand).param("actor",actor.userId())
                .param("action",action).param("type",type).param("target",target)
                .param("trace", UUID.randomUUID().toString()).update();
    }

    private static String code(String raw) {
        String value = AuthService.required(raw,64,"请输入有效的编码");
        if (!value.matches("[a-zA-Z0-9_-]+")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "编码只允许字母、数字、下划线和短横线");
        }
        return value;
    }

    private static String requireStatus(String status) {
        if (!"ACTIVE".equals(status) && !"DISABLED".equals(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "无效的状态");
        }
        return status;
    }

    private static String optional(String value,int max) {
        return value==null || value.isBlank() ? null : AuthService.required(value,max,"品牌资料长度超出限制");
    }

    private static String memberRole(String role) {
        if (role == null || !List.of("ENTERPRISE_ADMIN","OPERATOR","REVIEWER","VIEWER").contains(role)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "无效的企业角色");
        }
        return role;
    }

    private static void requirePlatform(Viewer actor) {
        if (actor.enterpriseId() != null || !"PLATFORM_ADMIN".equals(actor.role())) {
            throw AuthService.forbidden();
        }
    }

    private static void requireEnterprise(Viewer actor) {
        if (actor.enterpriseId() == null) {
            throw AuthService.forbidden();
        }
    }

    private static void requireEnterpriseAdmin(Viewer actor) {
        requireEnterprise(actor);
        if (!"ENTERPRISE_ADMIN".equals(actor.role())) {
            throw AuthService.forbidden();
        }
    }

    private static void requireBrandWriter(Viewer actor) {
        requireEnterprise(actor);
        if (!"ENTERPRISE_ADMIN".equals(actor.role()) && !"OPERATOR".equals(actor.role())) {
            throw AuthService.forbidden();
        }
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT,message);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND,"记录不存在");
    }

    public record EnterpriseInput(String code, String name, String loginName, String password) {}
    public record MemberInput(String loginName, String password, String role) {}
    public record ExistingMemberInput(String loginName, String role) {}
    public record MemberChange(String role, String status) {}
    public record BrandInput(String code,String name,String domain,String mainBusiness,String mainRegion) {}
    public record BrandChange(String name,String status,String domain,String mainBusiness,String mainRegion) {}
    public record Brand(long id,String code,String name,String status,String domain,String mainBusiness,String mainRegion) {}
    public record NamedResource(long id, String code, String name, String status) {}
    public record Member(long id, String loginName, String role, String status) {}
}
