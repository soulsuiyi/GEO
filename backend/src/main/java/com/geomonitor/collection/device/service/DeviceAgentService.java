package com.geomonitor.collection.device.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.geomonitor.account.repository.CollectionAccountRepository;
import com.geomonitor.account.service.CollectionAccountService;
import com.geomonitor.collection.device.dto.DeviceAgentCredentialResponse;
import com.geomonitor.collection.device.dto.DeviceLoginProbeResponse;
import com.geomonitor.collection.device.dto.DeviceLoginProbeResultRequest;
import com.geomonitor.collection.device.repository.DeviceAgentRepository;
import com.geomonitor.common.constants.BusinessTime;
import com.geomonitor.common.enums.CollectionLoginStatus;
import com.geomonitor.common.enums.DeviceLoginProbeOutcome;
import com.geomonitor.security.service.AuthService.Viewer;
import com.geomonitor.tenant.repository.TenantRepository;

@Service
@Profile("mysql")
public class DeviceAgentService {
    private final SecureRandom random = new SecureRandom();
    private final DeviceAgentRepository devices;
    private final CollectionAccountRepository accounts;
    private final CollectionAccountService accountService;
    private final TenantRepository tenants;

    public DeviceAgentService(DeviceAgentRepository devices, CollectionAccountRepository accounts,
                              CollectionAccountService accountService, TenantRepository tenants) {
        this.devices = devices;
        this.accounts = accounts;
        this.accountService = accountService;
        this.tenants = tenants;
    }

    @Transactional
    public DeviceAgentCredentialResponse issue(Viewer actor, long device) {
        long enterprise = accountService.lockAdmin(actor);
        byte[] entropy = new byte[32];
        random.nextBytes(entropy);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(entropy);
        if (!devices.storeCredential(enterprise, device, digest(token))) {
            throw notFound();
        }
        audit(actor, "ISSUE_AGENT_KEY", "COLLECTION_DEVICE", device);
        return new DeviceAgentCredentialResponse(device, token);
    }

    @Transactional
    public void revoke(Viewer actor, long device) {
        long enterprise = accountService.lockAdmin(actor);
        if (!devices.storeCredential(enterprise, device, null)) {
            throw notFound();
        }
        audit(actor, "REVOKE_AGENT_KEY", "COLLECTION_DEVICE", device);
    }

    @Transactional
    public void requestProbe(Viewer actor, long account, long session) {
        long enterprise = accountService.lockAdmin(actor);
        accounts.session(enterprise, account, session).orElseThrow(DeviceAgentService::notFound);
        if (!devices.requestProbe(enterprise, account, session)) {
            throw conflict("设备未配置采集凭据、会话不可用或已有验证正在执行");
        }
        audit(actor, "REQUEST_LOGIN_PROBE", "COLLECTION_SESSION", session);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Optional<DeviceLoginProbeResponse> claimProbe(long device, String credential,
                                                        String platformCode, String channelCode, String sessionRef,
                                                        String adapterCode) {
        long enterprise = lockDevice(device, credential);
        return devices.pendingProbe(enterprise, device, platformCode, channelCode, sessionRef, adapterCode).map(item -> {
            String token = UUID.randomUUID().toString();
            var expires = devices.claimProbe(enterprise, device, item.sessionId(), token);
            return new DeviceLoginProbeResponse(item.sessionId(), token, expires.toInstant(BusinessTime.OFFSET), item.platformCode(),
                    item.channelCode(), item.sessionRef());
        });
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void recordProbe(long device, String credential, long session, DeviceLoginProbeResultRequest input) {
        long enterprise = lockDevice(device, credential);
        if (input.outcome() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请提交登录验证结果");
        }
        String token = leaseToken(input.probeToken());
        var probe = devices.activeProbe(enterprise, device, session, token)
                .orElseThrow(() -> conflict("验证任务已过期、已结束或不属于此设备"));
        switch (input.outcome()) {
            case VERIFIED -> accounts.updateLogin(enterprise, probe.accountId(), session,
                    CollectionLoginStatus.VERIFIED.name(), null, true);
            case LOGIN_REQUIRED -> accounts.updateLogin(enterprise, probe.accountId(), session,
                    CollectionLoginStatus.REAUTH_REQUIRED.name(), DeviceLoginProbeOutcome.LOGIN_REQUIRED.name(), false);
            case CHECK_FAILED -> devices.failProbe(enterprise, session,
                    input.diagnostic() == null ? DeviceLoginProbeOutcome.CHECK_FAILED.name() : input.diagnostic().name());
        }
        devices.releaseDevice(enterprise, device, token);
    }

    /** 从设备凭据确定企业归属。企业锁内再次校验，轮换和撤销立即生效。 */
    long lockDevice(long device, String token) {
        if (token == null || !token.matches("[a-zA-Z0-9_-]{43}")) {
            throw unauthorized();
        }
        byte[] hash = digest(token);
        long enterprise = devices.enterpriseForCredential(device, hash).orElseThrow(DeviceAgentService::unauthorized);
        tenants.lockActiveEnterprise(enterprise).orElseThrow(DeviceAgentService::unauthorized);
        if (!devices.lockCredential(enterprise, device, hash)) {
            throw unauthorized();
        }
        return enterprise;
    }

    /** 只保存随机设备凭据的摘要，审计与查询接口都无需拿到原文。 */
    private static byte[] digest(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("系统不支持 SHA-256", ex);
        }
    }

    private void audit(Viewer actor, String action, String type, long target) {
        tenants.audit(actor.enterpriseId(), null, actor.userId(), action, type, target, UUID.randomUUID().toString());
    }

    static String leaseToken(String value) {
        if (value == null || !value.matches("[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "领取凭证格式不正确");
        }
        return value;
    }

    private static ResponseStatusException unauthorized() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "设备凭据无效");
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "记录不存在或设备已停用");
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
