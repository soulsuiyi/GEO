package com.geomonitor.tenant.service;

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

import com.geomonitor.brand.entity.Brand;
import com.geomonitor.common.enums.EnterpriseRole;
import com.geomonitor.common.enums.EnumCodes;
import com.geomonitor.common.enums.PlatformRole;
import com.geomonitor.common.enums.RecordStatus;
import com.geomonitor.security.service.AuthService;
import com.geomonitor.security.service.AuthService.Viewer;
import com.geomonitor.tenant.dto.CreateBrandRequest;
import com.geomonitor.tenant.dto.CreateEnterpriseRequest;
import com.geomonitor.tenant.dto.UpdateBrandRequest;
import com.geomonitor.tenant.entity.Enterprise;
import com.geomonitor.tenant.repository.TenantRepository;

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

    long createUser(String rawLogin, String password, String platformRole) {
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

    void insertMembership(long enterprise, long id, String role) {
        repository.insertMembership(enterprise, id, role);
    }

    void lockEnterprise(Viewer actor) {
        lockActiveEnterprise(actor.enterpriseId());
        repository.activeMember(actor.enterpriseId(), actor.userId(), actor.role())
                .orElseThrow(AuthService::forbidden);
    }

    void lockActiveEnterprise(long enterpriseId) {
        repository.lockActiveEnterprise(enterpriseId).orElseThrow(AuthService::forbidden);
    }

    void audit(Viewer actor, long enterprise, Long brand, String action, String type, long target) {
        repository.audit(enterprise, brand, actor.userId(), action, type, target, UUID.randomUUID().toString());
    }

    private static String code(String raw) {
        String value = AuthService.required(raw,64,"请输入有效的编码");
        if (!value.matches("[a-zA-Z0-9_-]+")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "编码只允许字母、数字、下划线和短横线");
        }
        return value;
    }

    static String requireStatus(String status) {
        if (!EnumCodes.contains(status, RecordStatus.values())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "无效的状态");
        }
        return status;
    }

    private static String optional(String value,int max) {
        return value==null || value.isBlank() ? null : AuthService.required(value,max,"品牌资料长度超出限制");
    }

    static void requirePlatform(Viewer actor) {
        if (actor.enterpriseId() != null || !PlatformRole.PLATFORM_ADMIN.name().equals(actor.role())) {
            throw AuthService.forbidden();
        }
    }

    static void requireEnterprise(Viewer actor) {
        if (actor.enterpriseId() == null) {
            throw AuthService.forbidden();
        }
    }

    private static void requireBrandWriter(Viewer actor) {
        requireEnterprise(actor);
        if (!EnterpriseRole.ENTERPRISE_ADMIN.name().equals(actor.role()) && !EnterpriseRole.OPERATOR.name().equals(actor.role())) {
            throw AuthService.forbidden();
        }
    }

    static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT,message);
    }

    static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND,"记录不存在");
    }
}
