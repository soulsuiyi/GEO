package com.geomonitor.service;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.geomonitor.common.enums.CollectionDeviceType;
import com.geomonitor.common.enums.CollectionLoginStatus;
import com.geomonitor.common.enums.EnterpriseRole;
import com.geomonitor.common.enums.EnumCodes;
import com.geomonitor.common.enums.RecordStatus;
import com.geomonitor.dto.CollectionAccountRequest;
import com.geomonitor.dto.CollectionDeviceRequest;
import com.geomonitor.dto.CollectionSessionRequest;
import com.geomonitor.entity.CollectionAccount;
import com.geomonitor.entity.CollectionAccountBrand;
import com.geomonitor.entity.CollectionAccountSession;
import com.geomonitor.repository.CollectionAccountRepository;
import com.geomonitor.repository.TenantRepository;
import com.geomonitor.repository.projection.CollectionAttemptRow;
import com.geomonitor.repository.projection.CollectionChannelAvailabilityRow;
import com.geomonitor.repository.projection.CollectionChannelRow;
import com.geomonitor.repository.projection.CollectionDeviceRow;
import com.geomonitor.service.AuthService.Viewer;

@Service
@Profile("mysql")
public class CollectionAccountService {
    private final CollectionAccountRepository repository;
    private final TenantRepository tenants;
    private final BrandAccessService brands;

    public CollectionAccountService(CollectionAccountRepository repository, TenantRepository tenants,
                                    BrandAccessService brands) {
        this.repository = repository;
        this.tenants = tenants;
        this.brands = brands;
    }

    @Transactional(readOnly = true)
    public List<AccountSummary> accounts(Viewer actor) {
        long enterprise = requireAdmin(actor);
        var grants = repository.grants(enterprise).stream()
                .collect(Collectors.groupingBy(CollectionAccountBrand::accountId));
        var sessions = repository.confirmedSessions(enterprise).stream()
                .collect(Collectors.groupingBy(CollectionAccountSession::accountId));
        return repository.accounts(enterprise).stream().map(account -> new AccountSummary(
                account,
                grants.getOrDefault(account.id(), List.of()).stream().map(CollectionAccountBrand::brandId).toList(),
                sessions.getOrDefault(account.id(), List.of()).stream()
                        .map(CollectionAccountSession::channelId).distinct().toList())).toList();
    }

    public AccountDetail detail(Viewer actor, long id) {
        long enterprise = requireAdmin(actor);
        return new AccountDetail(account(enterprise, id), repository.brandIds(enterprise, id),
                repository.sessions(enterprise, id), repository.attempts(enterprise, id));
    }

    public List<CollectionChannelRow> channels(Viewer actor) {
        requireAdmin(actor);
        return repository.channels().stream().filter(channel -> channel.adapterCode() != null).toList();
    }

    public List<CollectionDeviceRow> devices(Viewer actor) {
        return repository.devices(requireAdmin(actor));
    }

    @Transactional
    public CollectionAccount create(Viewer actor, CollectionAccountRequest input) {
        long enterprise = lockAdmin(actor);
        if (input.platformId() == null || !repository.platformExists(input.platformId())) {
            throw invalid("请选择有效的平台");
        }
        long id = repository.insertAccount(enterprise, input.platformId(), alias(input), masked(input.maskedIdentifier()));
        audit(actor, null, "CREATE", "COLLECTION_ACCOUNT", id);
        return account(enterprise, id);
    }

    @Transactional
    public CollectionAccount update(Viewer actor, long id, CollectionAccountRequest input) {
        long enterprise = lockAdmin(actor);
        CollectionAccount current = account(enterprise, id);
        if (input.platformId() != null && input.platformId() != current.platformId()) {
            throw invalid("已登记账号的平台不能修改");
        }
        if (!EnumCodes.contains(input.status(), RecordStatus.ACTIVE, RecordStatus.DISABLED)) {
            throw invalid("请选择有效的启停状态");
        }
        repository.updateAccount(enterprise, id, alias(input), masked(input.maskedIdentifier()), input.status());
        audit(actor, null, "UPDATE", "COLLECTION_ACCOUNT", id);
        return account(enterprise, id);
    }

    @Transactional
    public long registerDevice(Viewer actor, CollectionDeviceRequest input) {
        long enterprise = lockAdmin(actor);
        if (!EnumCodes.contains(input.deviceType(), CollectionDeviceType.PC,
                CollectionDeviceType.ANDROID, CollectionDeviceType.IOS)) {
            throw invalid("请选择有效的设备类型");
        }
        String code = identifier(input.deviceCode(), "设备编码");
        try {
            long id = repository.insertDevice(enterprise, code, input.deviceType());
            audit(actor, null, "CREATE", "COLLECTION_DEVICE", id);
            return id;
        } catch (DuplicateKeyException ex) {
            throw conflict("设备编码不可用");
        }
    }

    @Transactional
    public void changeGrant(Viewer actor, long id, long brandId, boolean grant) {
        long enterprise = lockAdmin(actor);
        account(enterprise, id);
        if (grant) {
            brands.lockWritableBrand(actor, brandId);
            repository.grantBrand(enterprise, id, brandId);
        } else {
            brands.requireBrand(actor, brandId);
            repository.revokeBrand(enterprise, id, brandId);
        }
        audit(actor, brandId, grant ? "GRANT" : "REVOKE", "COLLECTION_ACCOUNT", id);
    }

    @Transactional
    public void bind(Viewer actor, long id, CollectionSessionRequest input) {
        long enterprise = lockAdmin(actor);
        CollectionAccount current = account(enterprise, id);
        var channel = channels(actor).stream()
                .filter(item -> item.id() == input.channelId() && item.platformId() == current.platformId())
                .findFirst().orElseThrow(() -> invalid("渠道不属于当前平台或尚未启用"));
        var device = repository.devices(enterprise).stream().filter(item -> item.id() == input.deviceId())
                .findFirst().orElseThrow(CollectionAccountService::notFound);
        if (!device.deviceType().equals(channel.deviceType()) || !"ENABLED".equals(device.status())) {
            throw invalid("设备类型或状态与渠道不匹配");
        }
        String reference = identifier(input.sessionRef(), "会话标识");
        if (repository.activeReference(enterprise, device.id(), reference)) {
            throw conflict("设备会话已绑定");
        }
        try {
            repository.bind(enterprise, id, channel.id(), device.id(), reference);
        } catch (DuplicateKeyException ex) {
            throw conflict("账号已绑定此渠道和设备");
        }
        audit(actor, null, "BIND", "COLLECTION_ACCOUNT", id);
    }

    /** 管理员在原设备核对后记录结果，自动验证由渠道采集进程接入。 */
    @Transactional
    public void recordLogin(Viewer actor, long id, long sessionId, CollectionLoginStatus status) {
        long enterprise = lockAdmin(actor);
        account(enterprise, id);
        requireSession(enterprise, id, sessionId);
        boolean confirmed = status == CollectionLoginStatus.MANUAL_CONFIRMED;
        repository.updateLogin(enterprise, id, sessionId, status.name(), confirmed ? null : "LOGIN_REQUIRED", confirmed);
        audit(actor, null, confirmed ? "CONFIRM_LOGIN" : "REAUTH_REQUIRED", "COLLECTION_SESSION", sessionId);
    }

    @Transactional
    public void unbind(Viewer actor, long id, long sessionId) {
        long enterprise = lockAdmin(actor);
        account(enterprise, id);
        requireSession(enterprise, id, sessionId);
        repository.unbind(enterprise, id, sessionId);
        audit(actor, null, "UNBIND", "COLLECTION_SESSION", sessionId);
    }

    public List<CollectionChannelAvailabilityRow> availability(Viewer actor, long brandId) {
        brands.requireBrand(actor, brandId);
        return repository.availability(actor.enterpriseId(), brandId);
    }

    /** 账号列表的品牌授权与已确认渠道摘要。 */
    public record AccountSummary(CollectionAccount account, List<Long> brandIds, List<Long> confirmedChannelIds) {}

    /** 企业管理员可回查的账号详情与最近采集记录。 */
    public record AccountDetail(CollectionAccount account, List<Long> brandIds, List<CollectionAccountSession> sessions,
                                List<CollectionAttemptRow> attempts) {}

    private long requireAdmin(Viewer actor) {
        if (actor.enterpriseId() == null || !EnterpriseRole.ENTERPRISE_ADMIN.name().equals(actor.role())) {
            throw AuthService.forbidden();
        }
        return actor.enterpriseId();
    }

    /** 与成员变更按同一顺序锁企业，避免已撤销权限的管理员完成写入。 */
    long lockAdmin(Viewer actor) {
        long enterprise = requireAdmin(actor);
        tenants.lockActiveEnterprise(enterprise).orElseThrow(AuthService::forbidden);
        tenants.activeMember(enterprise, actor.userId(), actor.role()).orElseThrow(AuthService::forbidden);
        return enterprise;
    }

    private CollectionAccount account(long enterprise, long id) {
        return repository.account(enterprise, id).orElseThrow(CollectionAccountService::notFound);
    }

    private void requireSession(long enterprise, long id, long sessionId) {
        repository.session(enterprise, id, sessionId).orElseThrow(CollectionAccountService::notFound);
    }

    private void audit(Viewer actor, Long brand, String action, String type, long target) {
        tenants.audit(actor.enterpriseId(), brand, actor.userId(), action, type, target, UUID.randomUUID().toString());
    }

    private static String alias(CollectionAccountRequest input) {
        return AuthService.required(input.alias(), 100, "请输入账号别名");
    }

    /** 固定保留掩码和最多四位识别后缀，完整标识不进入库表。 */
    private static String masked(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        if (value.matches("\\*{4}[a-zA-Z0-9]{0,4}")) {
            return value;
        }
        return value.length() > 4 && value.substring(value.length() - 4).matches("[a-zA-Z0-9]{4}")
                ? "****" + value.substring(value.length() - 4) : "****";
    }

    private static String identifier(String raw, String label) {
        String value = AuthService.required(raw, 100, "请输入" + label);
        if (!value.matches("[a-zA-Z0-9_-]+")) {
            throw invalid(label + "只允许字母、数字、下划线和短横线");
        }
        return value;
    }

    private static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "记录不存在");
    }
}
