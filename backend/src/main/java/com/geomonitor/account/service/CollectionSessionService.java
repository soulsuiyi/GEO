package com.geomonitor.account.service;

import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.geomonitor.account.dto.CollectionSessionRequest;
import com.geomonitor.account.entity.CollectionAccount;
import com.geomonitor.account.repository.CollectionAccountRepository;
import com.geomonitor.brand.service.BrandAccessService;
import com.geomonitor.common.enums.CollectionLoginStatus;
import com.geomonitor.security.service.AuthService.Viewer;

/** 管理采集账号的品牌授权、设备绑定与人工登录确认。 */
@Service
@Profile("mysql")
public class CollectionSessionService {
    private final CollectionAccountRepository repository;
    private final CollectionAccountService accounts;
    private final BrandAccessService brands;

    public CollectionSessionService(CollectionAccountRepository repository,
                                    CollectionAccountService accounts,
                                    BrandAccessService brands) {
        this.repository = repository;
        this.accounts = accounts;
        this.brands = brands;
    }

    @Transactional
    public void changeGrant(Viewer actor, long id, long brandId, boolean grant) {
        long enterprise = accounts.lockAdmin(actor);
        accounts.account(enterprise, id);
        if (grant) {
            brands.lockWritableBrand(actor, brandId);
            repository.grantBrand(enterprise, id, brandId);
        } else {
            brands.requireBrand(actor, brandId);
            repository.revokeBrand(enterprise, id, brandId);
        }
        accounts.audit(actor, brandId, grant ? "GRANT" : "REVOKE", "COLLECTION_ACCOUNT", id);
    }

    @Transactional
    public void bind(Viewer actor, long id, CollectionSessionRequest input) {
        long enterprise = accounts.lockAdmin(actor);
        CollectionAccount current = accounts.account(enterprise, id);
        var channel = accounts.channels(actor).stream()
                .filter(item -> item.id() == input.channelId() && item.platformId() == current.platformId())
                .findFirst().orElseThrow(() -> CollectionAccountService.invalid("渠道不属于当前平台或尚未启用"));
        var device = repository.devices(enterprise).stream().filter(item -> item.id() == input.deviceId())
                .findFirst().orElseThrow(CollectionAccountService::notFound);
        if (!device.deviceType().equals(channel.deviceType()) || !"ENABLED".equals(device.status())) {
            throw CollectionAccountService.invalid("设备类型或状态与渠道不匹配");
        }
        String reference = CollectionAccountService.identifier(input.sessionRef(), "会话标识");
        if (repository.activeReference(enterprise, device.id(), reference)) {
            throw CollectionAccountService.conflict("设备会话已绑定");
        }
        try {
            repository.bind(enterprise, id, channel.id(), device.id(), reference);
        } catch (DuplicateKeyException ex) {
            throw CollectionAccountService.conflict("账号已绑定此渠道和设备");
        }
        accounts.audit(actor, null, "BIND", "COLLECTION_ACCOUNT", id);
    }

    /** 管理员在原设备核对后记录结果，自动验证由渠道采集进程接入。 */
    @Transactional
    public void recordLogin(Viewer actor, long id, long sessionId, CollectionLoginStatus status) {
        long enterprise = accounts.lockAdmin(actor);
        accounts.account(enterprise, id);
        requireSession(enterprise, id, sessionId);
        boolean confirmed = status == CollectionLoginStatus.MANUAL_CONFIRMED;
        repository.updateLogin(enterprise, id, sessionId, status.name(), confirmed ? null : "LOGIN_REQUIRED", confirmed);
        accounts.audit(actor, null, confirmed ? "CONFIRM_LOGIN" : "REAUTH_REQUIRED", "COLLECTION_SESSION", sessionId);
    }

    @Transactional
    public void unbind(Viewer actor, long id, long sessionId) {
        long enterprise = accounts.lockAdmin(actor);
        accounts.account(enterprise, id);
        requireSession(enterprise, id, sessionId);
        repository.unbind(enterprise, id, sessionId);
        accounts.audit(actor, null, "UNBIND", "COLLECTION_SESSION", sessionId);
    }

    private void requireSession(long enterprise, long id, long sessionId) {
        repository.session(enterprise, id, sessionId).orElseThrow(CollectionAccountService::notFound);
    }
}
