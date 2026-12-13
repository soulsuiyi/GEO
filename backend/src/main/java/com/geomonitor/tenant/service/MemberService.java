package com.geomonitor.tenant.service;

import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.geomonitor.common.enums.EnterpriseRole;
import com.geomonitor.common.enums.EnumCodes;
import com.geomonitor.common.enums.PlatformRole;
import com.geomonitor.common.enums.RecordStatus;
import com.geomonitor.security.service.AuthService;
import com.geomonitor.security.service.AuthService.Viewer;
import com.geomonitor.tenant.dto.AddMemberRequest;
import com.geomonitor.tenant.dto.CreateMemberRequest;
import com.geomonitor.tenant.dto.UpdateMemberRequest;
import com.geomonitor.tenant.repository.TenantRepository;
import com.geomonitor.tenant.repository.projection.EnterpriseMemberRow;

/** 成员开通、加入与角色变更，企业锁保护最后一名管理员。 */
@Service
@Profile("mysql")
public class MemberService {
    private final TenantRepository repository;
    private final TenantService tenants;

    public MemberService(TenantRepository repository,
                         TenantService tenants) {
        this.repository = repository;
        this.tenants = tenants;
    }

    public List<EnterpriseMemberRow> members(Viewer actor) {
        requireEnterpriseAdmin(actor);
        return repository.members(actor.enterpriseId());
    }

    @Transactional
    public EnterpriseMemberRow createMember(Viewer actor, CreateMemberRequest input) {
        requireEnterpriseAdmin(actor);
        String role = memberRole(input.role());
        tenants.lockEnterprise(actor);
        String login = AuthService.required(input.loginName(), 128, "请输入登录账号");
        long id = tenants.createUser(login, input.password(), PlatformRole.NONE.name());
        tenants.insertMembership(actor.enterpriseId(), id, role);
        tenants.audit(actor, actor.enterpriseId(), null, "CREATE", "MEMBER", id);
        return new EnterpriseMemberRow(id, login, role, RecordStatus.ACTIVE.name());
    }

    @Transactional
    public EnterpriseMemberRow addExistingMember(Viewer actor, long enterpriseId, AddMemberRequest input) {
        TenantService.requirePlatform(actor);
        tenants.lockActiveEnterprise(enterpriseId);
        String role = memberRole(input.role());
        String login = AuthService.required(input.loginName(), 128, "请输入登录账号");
        long id = repository.activeUserId(login).orElseThrow(TenantService::notFound);
        try {
            tenants.insertMembership(enterpriseId, id, role);
        } catch (DuplicateKeyException e) {
            throw TenantService.conflict("该账号已经是本企业成员");
        }
        tenants.audit(actor, enterpriseId, null, "ADD", "MEMBER", id);
        return new EnterpriseMemberRow(id, login, role, RecordStatus.ACTIVE.name());
    }

    @Transactional
    public void changeMember(Viewer actor, long id, UpdateMemberRequest input) {
        requireEnterpriseAdmin(actor);
        String role = memberRole(input.role());
        String status = TenantService.requireStatus(input.status());
        if (actor.userId() == id) {
            throw TenantService.conflict("不能修改自己的企业角色或状态");
        }
        long enterprise = actor.enterpriseId();
        tenants.lockEnterprise(actor);
        // 锁定企业后检查其他管理员，避免并发停用或降权导致管理员清零。
        String previous = repository.memberRole(enterprise, id).orElseThrow(TenantService::notFound);
        if (EnterpriseRole.ENTERPRISE_ADMIN.name().equals(previous) && (!role.equals(previous) || !RecordStatus.ACTIVE.name().equals(status))) {
            long others = repository.countOtherAdmins(enterprise, id);
            if (others == 0) {
                throw TenantService.conflict("企业须保留至少一名启用的管理员");
            }
        }
        repository.updateMember(enterprise, id, role, status);
        if (RecordStatus.DISABLED.name().equals(status)) {
            repository.revokeMemberSessions(enterprise, id);
        }
        tenants.audit(actor, enterprise, null, "UPDATE", "MEMBER", id);
    }

    private static String memberRole(String role) {
        if (!EnumCodes.contains(role, EnterpriseRole.values())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "无效的企业角色");
        }
        return role;
    }

    private static void requireEnterpriseAdmin(Viewer actor) {
        TenantService.requireEnterprise(actor);
        if (!EnterpriseRole.ENTERPRISE_ADMIN.name().equals(actor.role())) {
            throw AuthService.forbidden();
        }
    }
}
