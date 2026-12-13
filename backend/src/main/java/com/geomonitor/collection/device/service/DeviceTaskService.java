package com.geomonitor.collection.device.service;

import java.util.Optional;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.geomonitor.account.repository.CollectionAccountRepository;
import com.geomonitor.collection.device.dto.DeviceCaptureCitation;
import com.geomonitor.collection.device.dto.DeviceCollectionLeaseResponse;
import com.geomonitor.collection.device.dto.DeviceCollectionResultRequest;
import com.geomonitor.collection.device.repository.DeviceCollectionRepository;
import com.geomonitor.common.constants.BusinessTime;
import com.geomonitor.common.enums.CitationOrigin;
import com.geomonitor.common.enums.CollectionLoginStatus;
import com.geomonitor.common.enums.DeviceTaskOutcome;
import com.geomonitor.evidence.service.CaptureEvidence;
import com.geomonitor.monitoring.repository.MonitoringRepository;
import com.geomonitor.security.service.AuthService;

/** 在设备租约内领取任务并校验回写权限，重复成功回写复用原结果。 */
@Service
@Profile("mysql")
public class DeviceTaskService {
    private static final int LEASE_SECONDS = 120;
    private static final int MAX_ATTEMPTS = 3;
    private final DeviceCollectionRepository tasks;
    private final MonitoringRepository monitoring;
    private final CollectionAccountRepository accounts;
    private final DeviceAgentService deviceAgents;

    public DeviceTaskService(DeviceCollectionRepository tasks,
                             MonitoringRepository monitoring,
                             CollectionAccountRepository accounts,
                             DeviceAgentService deviceAgents) {
        this.tasks = tasks;
        this.monitoring = monitoring;
        this.accounts = accounts;
        this.deviceAgents = deviceAgents;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Optional<DeviceCollectionLeaseResponse> claim(long device, String credential,
                                                        String platformCode, String channelCode, String sessionRef,
                                                        String adapterCode) {
        long enterprise = deviceAgents.lockDevice(device, credential);
        tasks.expire(enterprise, MAX_ATTEMPTS);
        return tasks.candidate(enterprise, device, platformCode, channelCode, sessionRef, adapterCode).map(task -> {
            String token = UUID.randomUUID().toString();
            var expires = tasks.claim(enterprise, device, task, token, LEASE_SECONDS);
            return new DeviceCollectionLeaseResponse(task.taskId(), task.batchId(), device, token, expires.toInstant(BusinessTime.OFFSET),
                    task.platformCode(), task.channelCode(), task.sessionRef(), task.question());
        });
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Long complete(long device, String credential, long task, DeviceCollectionResultRequest input) {
        long enterprise = deviceAgents.lockDevice(device, credential);
        String token = DeviceAgentService.leaseToken(input.leaseToken());
        var lease = tasks.lease(enterprise, device, task, token).orElseThrow(() -> conflict("任务领取凭证已失效"));
        if ("SUCCEEDED".equals(lease.status()) && input.failure() == null) {
            return tasks.resultId(enterprise, task);
        }
        if (!"RUNNING".equals(lease.status()) || !lease.leaseValid()) {
            throw conflict("任务已结束或领取凭证已过期");
        }
        if (!monitoring.lockActiveBrand(enterprise, lease.brandId())) {
            throw conflict("任务品牌已经停用");
        }
        // 回写时复核绑定和品牌授权，撤销授权后拒绝旧执行者提交结果。
        if (!tasks.eligible(enterprise, lease.brandId(), lease.channelId(), lease.sessionId())) {
            throw conflict("任务会话已停用或品牌授权已撤销");
        }
        if (input.failure() == null) {
            String answer = AuthService.required(input.answer(), 200_000, "请提交有效回答");
            String model = input.modelVersion();
            if (model != null && model.length() > 100) {
                throw invalid("模型版本最多 100 字符");
            }
            var citations = CaptureEvidence.validatedCitations(input.citations());
            byte[] screenshot = CaptureEvidence.decodeScreenshot(input.screenshotPng());
            long result = tasks.saveResult(enterprise, lease, answer, model);
            int sequence = 1;
            for (DeviceCaptureCitation citation : citations) {
                monitoring.insertCitation(result, sequence++, citation.url(), citation.snippet(), CitationOrigin.DEVICE_PAGE);
            }
            if (screenshot != null) {
                tasks.saveScreenshot(enterprise, lease.brandId(), result, screenshot);
            }
            tasks.finish(enterprise, device, lease, token, "SUCCEEDED", "SUCCEEDED", "DEVICE_SUCCEEDED", null);
            return result;
        }
        // 只保存白名单原因码，设备端的原始报错可能包含页面正文或连接配置。
        String diagnostic = input.diagnostic() == null ? null : input.diagnostic().name();
        if (input.failure() == DeviceTaskOutcome.LOGIN_REQUIRED) {
            accounts.updateLogin(enterprise, lease.accountId(), lease.sessionId(),
                    CollectionLoginStatus.REAUTH_REQUIRED.name(), input.failure().name(), false);
            tasks.finish(enterprise, device, lease, token, "PAUSED", "PAUSED", input.failure().name(), diagnostic);
            return null;
        }
        boolean retry = input.failure() == DeviceTaskOutcome.TEMPORARY_FAILURE && lease.attemptNo() < MAX_ATTEMPTS;
        tasks.finish(enterprise, device, lease, token, retry ? "RETRY_WAIT" : "FAILED", "FAILED",
                input.failure().name(), diagnostic);
        return null;
    }

    private static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
