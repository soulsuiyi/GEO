package com.geomonitor.account.service;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.geomonitor.account.dto.CollectionAccountRequest;
import com.geomonitor.account.dto.CollectionDeviceRequest;
import com.geomonitor.account.entity.CollectionAccount;
import com.geomonitor.account.entity.CollectionAccountBrand;
import com.geomonitor.account.entity.CollectionAccountSession;
import com.geomonitor.account.repository.CollectionAccountRepository;
import com.geomonitor.account.repository.projection.CollectionAttemptRow;
import com.geomonitor.account.repository.projection.CollectionChannelAvailabilityRow;
import com.geomonitor.account.repository.projection.CollectionChannelRow;
import com.geomonitor.account.repository.projection.CollectionDeviceRow;
import com.geomonitor.brand.service.BrandAccessService;
import com.geomonitor.common.enums.CollectionDeviceType;
import com.geomonitor.common.enums.EnterpriseRole;
import com.geomonitor.common.enums.EnumCodes;
import com.geomonitor.common.enums.RecordStatus;
import com.geomonitor.security.service.AuthService;
import com.geomonitor.security.service.AuthService.Viewer;
import com.geomonitor.tenant.repository.TenantRepository;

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
    public long lockAdmin(Viewer actor) {
        long enterprise = requireAdmin(actor);
        tenants.lockActiveEnterprise(enterprise).orElseThrow(AuthService::forbidden);
        tenants.activeMember(enterprise, actor.userId(), actor.role()).orElseThrow(AuthService::forbidden);
        return enterprise;
    }

    CollectionAccount account(long enterprise, long id) {
        return repository.account(enterprise, id).orElseThrow(CollectionAccountService::notFound);
    }

    void audit(Viewer actor, Long brand, String action, String type, long target) {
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

    static String identifier(String raw, String label) {
        String value = AuthService.required(raw, 100, "请输入" + label);
        if (!value.matches("[a-zA-Z0-9_-]+")) {
            throw invalid(label + "只允许字母、数字、下划线和短横线");
        }
        return value;
    }

    static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "记录不存在");
    }
}
