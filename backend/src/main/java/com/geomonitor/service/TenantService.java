package com.geomonitor.service;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.geomonitor.common.enums.EnterpriseRole;
import com.geomonitor.common.enums.EnumCodes;
import com.geomonitor.common.enums.PlatformRole;
import com.geomonitor.common.enums.RecordStatus;
import com.geomonitor.dto.AddMemberRequest;
import com.geomonitor.dto.CreateBrandRequest;
import com.geomonitor.dto.CreateEnterpriseRequest;
import com.geomonitor.dto.CreateMemberRequest;
import com.geomonitor.dto.UpdateBrandRequest;
import com.geomonitor.dto.UpdateMemberRequest;
import com.geomonitor.entity.Brand;
import com.geomonitor.entity.Enterprise;
import com.geomonitor.repository.TenantRepository;
import com.geomonitor.repository.projection.EnterpriseMemberRow;
import com.geomonitor.service.AuthService.Viewer;

@Service
@Profile("mysql")
public class TenantService {
    private final TenantRepository repository;
    private final PasswordEncoder passwords;

    public TenantService(TenantRepository repository, PasswordEncoder passwords) {
        this.repository = repository;
        this.passwords = passwords;
    }

    public List<Enterprise> enterprises(Viewer actor) {
        requirePlatform(actor);
        return repository.enterprises();
    }

    @Transactional
    public Enterprise createEnterprise(Viewer actor, CreateEnterpriseRequest input) {
        requirePlatform(actor);
        String code = code(input.code());
        String name = AuthService.required(input.name(), 150, "请输入企业名称");
        long id;
        try {

            id = repository.insertEnterprise(code, name);
        } catch (DuplicateKeyException e) {
            throw conflict("企业编码已存在");
        }
        // 企业、初始账号和管理员关系同事务创建，避免开通后无人可管理。
        long admin = createUser(input.loginName(), input.password(), PlatformRole.NONE.name());
        insertMembership(id, admin, EnterpriseRole.ENTERPRISE_ADMIN.name());
        audit(actor, id, null, "CREATE", "ENTERPRISE", id);
        return new Enterprise(id, code, name, RecordStatus.ACTIVE.name());
    }

    @Transactional
    public void enterpriseStatus(Viewer actor, long id, String status) {
        requirePlatform(actor);
        requireStatus(status);
        if (repository.updateEnterpriseStatus(id, status) == 0) {
            throw notFound();
        }
        if (RecordStatus.DISABLED.name().equals(status)) {
            repository.revokeEnterpriseSessions(id);
        }
        audit(actor, id, null, "STATUS", "ENTERPRISE", id);
    }

    public List<EnterpriseMemberRow> members(Viewer actor) {
        requireEnterpriseAdmin(actor);
        return repository.members(actor.enterpriseId());
    }

    @Transactional
    public EnterpriseMemberRow createMember(Viewer actor, CreateMemberRequest input) {
        requireEnterpriseAdmin(actor);
        String role = memberRole(input.role());
        lockEnterprise(actor);
        String login = AuthService.required(input.loginName(), 128, "请输入登录账号");
        long id = createUser(login, input.password(), PlatformRole.NONE.name());
        insertMembership(actor.enterpriseId(), id, role);
        audit(actor, actor.enterpriseId(), null, "CREATE", "MEMBER", id);
        return new EnterpriseMemberRow(id, login, role, RecordStatus.ACTIVE.name());
    }

    @Transactional
    public EnterpriseMemberRow addExistingMember(Viewer actor, long enterpriseId, AddMemberRequest input) {
        requirePlatform(actor);
        lockActiveEnterprise(enterpriseId);
        String role = memberRole(input.role());
        String login = AuthService.required(input.loginName(), 128, "请输入登录账号");
        long id = repository.activeUserId(login).orElseThrow(TenantService::notFound);
        try {
            insertMembership(enterpriseId, id, role);
        } catch (DuplicateKeyException e) {
            throw conflict("该账号已经是本企业成员");
        }
        audit(actor, enterpriseId, null, "ADD", "MEMBER", id);
        return new EnterpriseMemberRow(id, login, role, RecordStatus.ACTIVE.name());
    }

    @Transactional
    public void changeMember(Viewer actor, long id, UpdateMemberRequest input) {
        requireEnterpriseAdmin(actor);
        String role = memberRole(input.role());
        String status = requireStatus(input.status());
        if (actor.userId() == id) {
            throw conflict("不能修改自己的企业角色或状态");
        }
        long enterprise = actor.enterpriseId();
        lockEnterprise(actor);
        // 锁定企业后检查其他管理员，避免并发停用或降权导致管理员清零。
        String previous = repository.memberRole(enterprise, id).orElseThrow(TenantService::notFound);
        if (EnterpriseRole.ENTERPRISE_ADMIN.name().equals(previous) && (!role.equals(previous) || !RecordStatus.ACTIVE.name().equals(status))) {
            long others = repository.countOtherAdmins(enterprise, id);
            if (others == 0) {
                throw conflict("企业须保留至少一名启用的管理员");
            }
        }
        repository.updateMember(enterprise, id, role, status);
        if (RecordStatus.DISABLED.name().equals(status)) {
            repository.revokeMemberSessions(enterprise, id);
        }
        audit(actor, enterprise, null, "UPDATE", "MEMBER", id);
    }

    public List<Brand> brands(Viewer actor) {
        requireEnterprise(actor);
        return repository.brands(actor.enterpriseId());
    }

    public Brand brand(Viewer actor, long brandId) {
        requireEnterprise(actor);
        return repository.brand(actor.enterpriseId(), brandId)
                .orElseThrow(TenantService::notFound);
    }

    @Transactional
    public Brand createBrand(Viewer actor, CreateBrandRequest input) {
        requireBrandWriter(actor);
        lockEnterprise(actor);
        String code = code(input.code());
        String name = AuthService.required(input.name(), 150, "请输入品牌名称");
        try {

            long id = repository.insertBrand(actor.enterpriseId(), code, name, optional(input.domain(),253), optional(input.mainBusiness(),300), optional(input.mainRegion(),150));
            audit(actor, actor.enterpriseId(), id, "CREATE", "BRAND", id);
            return brand(actor,id);
        } catch (DuplicateKeyException e) {
            throw conflict("本企业的品牌编码已存在");
        }
    }

    @Transactional
    public Brand changeBrand(Viewer actor, long id, UpdateBrandRequest input) {
        requireBrandWriter(actor);
        lockEnterprise(actor);
        Brand existing = brand(actor, id);
        String name = AuthService.required(input.name(), 150, "请输入品牌名称");
        String status = requireStatus(input.status());
        repository.updateBrand(actor.enterpriseId(), id, name, status, input.domain()==null?existing.domain():optional(input.domain(),253), input.mainBusiness()==null?existing.mainBusiness():optional(input.mainBusiness(),300), input.mainRegion()==null?existing.mainRegion():optional(input.mainRegion(),150));
        audit(actor, actor.enterpriseId(), id, "UPDATE", "BRAND", id);
        return brand(actor,id);
    }

    @Transactional
    public void bootstrap(String login, String password) {
        if (login.isBlank() && password.isBlank()) {
            return;
        }
        long count = repository.countPlatformAdmins();
        if (count == 0) {
            createUser(login, password, PlatformRole.PLATFORM_ADMIN.name());
        }
    }

    private long createUser(String rawLogin, String password, String platformRole) {
        String login = AuthService.required(rawLogin, 128, "请输入登录账号");
        if (password == null || password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "密码至少 12 个字符，UTF-8 不超过 72 字节");
        }
        try {

            return repository.insertUser(login, passwords.encode(password), platformRole);
        } catch (DuplicateKeyException e) {
            throw conflict("登录账号已存在");
        }
    }

    private void insertMembership(long enterprise, long id, String role) {
        repository.insertMembership(enterprise, id, role);
    }

    private void lockEnterprise(Viewer actor) {
        lockActiveEnterprise(actor.enterpriseId());
        repository.activeMember(actor.enterpriseId(), actor.userId(), actor.role())
                .orElseThrow(AuthService::forbidden);
    }

    private void lockActiveEnterprise(long enterpriseId) {
        repository.lockActiveEnterprise(enterpriseId).orElseThrow(AuthService::forbidden);
    }

    private void audit(Viewer actor, long enterprise, Long brand, String action, String type, long target) {
        repository.audit(enterprise, brand, actor.userId(), action, type, target, UUID.randomUUID().toString());
    }

    private static String code(String raw) {
        String value = AuthService.required(raw,64,"请输入有效的编码");
        if (!value.matches("[a-zA-Z0-9_-]+")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "编码只允许字母、数字、下划线和短横线");
        }
        return value;
    }

    private static String requireStatus(String status) {
        if (!EnumCodes.contains(status, RecordStatus.values())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "无效的状态");
        }
        return status;
    }

    private static String optional(String value,int max) {
        return value==null || value.isBlank() ? null : AuthService.required(value,max,"品牌资料长度超出限制");
    }

    private static String memberRole(String role) {
        if (!EnumCodes.contains(role, EnterpriseRole.values())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "无效的企业角色");
        }
        return role;
    }

    private static void requirePlatform(Viewer actor) {
        if (actor.enterpriseId() != null || !PlatformRole.PLATFORM_ADMIN.name().equals(actor.role())) {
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
        if (!EnterpriseRole.ENTERPRISE_ADMIN.name().equals(actor.role())) {
            throw AuthService.forbidden();
        }
    }

    private static void requireBrandWriter(Viewer actor) {
        requireEnterprise(actor);
        if (!EnterpriseRole.ENTERPRISE_ADMIN.name().equals(actor.role()) && !EnterpriseRole.OPERATOR.name().equals(actor.role())) {
            throw AuthService.forbidden();
        }
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT,message);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND,"记录不存在");
    }
}
