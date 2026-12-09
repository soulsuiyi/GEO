package com.geomonitor.service;

import java.net.URI;
import java.nio.ByteBuffer;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.geomonitor.common.enums.CollectionLoginStatus;
import com.geomonitor.common.enums.DeviceTaskOutcome;
import com.geomonitor.dto.DeviceCollectionBatchRequest;
import com.geomonitor.dto.DeviceCollectionLeaseResponse;
import com.geomonitor.dto.DeviceCollectionResultRequest;
import com.geomonitor.dto.DeviceCaptureCitation;
import com.geomonitor.repository.CollectionAccountRepository;
import com.geomonitor.repository.DeviceCollectionRepository;
import com.geomonitor.repository.MonitoringRepository;
import com.geomonitor.repository.projection.CollectionChannelRow;
import com.geomonitor.repository.projection.DeviceBatchTaskRow;
import com.geomonitor.repository.projection.DeviceBatchRow;
import com.geomonitor.repository.projection.DeviceCaptureCitationRow;
import com.geomonitor.repository.projection.MonitoringQuestionRow;
import com.geomonitor.service.AuthService.Viewer;

/** 异步设备采集流程，按企业事务串行化短暂的派发和回写。 */
@Service
@Profile("mysql")
public class DeviceCollectionService {
    private static final int LEASE_SECONDS = 120;
    private static final int MAX_ATTEMPTS = 3;
    private static final int MAX_QUESTIONS = 100;
    private static final int MAX_CHANNELS = 24;
    private static final int MAX_SCREENSHOT_BYTES = 1_048_576;
    private static final int MAX_CITATIONS = 30;

    private final DeviceCollectionRepository tasks;
    private final MonitoringRepository monitoring;
    private final CollectionAccountRepository accounts;
    private final CollectionAccountService accountService;
    private final DeviceAgentService deviceAgents;
    private final BrandAccessService brands;
    private final ObjectMapper json;
    private final Clock clock;

    public DeviceCollectionService(DeviceCollectionRepository tasks, MonitoringRepository monitoring,
                                   CollectionAccountRepository accounts, CollectionAccountService accountService,
                                   DeviceAgentService deviceAgents,
                                   BrandAccessService brands, ObjectMapper json, Clock clock) {
        this.tasks = tasks;
        this.monitoring = monitoring;
        this.accounts = accounts;
        this.accountService = accountService;
        this.deviceAgents = deviceAgents;
        this.brands = brands;
        this.json = json;
        this.clock = clock;
    }

    @Transactional
    public long createBatch(Viewer actor, long brand, DeviceCollectionBatchRequest input) {
        long enterprise = accountService.lockAdmin(actor);
        brands.lockWritableBrand(actor, brand);
        var channelIds = selected(input.channelIds(), MAX_CHANNELS, "请选择有效的真实端渠道");
        var questionIds = selected(input.questionIds(), MAX_QUESTIONS, "请选择有效的已确认问题");
        var channels = accounts.channels().stream().collect(Collectors.toMap(CollectionChannelRow::id, Function.identity()));
        var questions = monitoring.selectedQuestions(enterprise, brand, questionIds).stream()
                .collect(Collectors.toMap(MonitoringQuestionRow::id, Function.identity()));
        if (!questions.keySet().containsAll(questionIds)) {
            throw invalid("部分问题未确认或不在当前品牌的可采样题集");
        }
        for (long channel : channelIds) {
            if (!channels.containsKey(channel)) {
                throw invalid("真实端渠道不存在或尚未启用");
            }
            if (!tasks.eligible(enterprise, brand, channel, null)) {
                throw conflict("渠道没有已授权且确认登录的设备会话");
            }
        }

        long batch = monitoring.insertBatch(enterprise, brand, null, "MANUAL", LocalDateTime.now(clock),
                write(Map.of("mode", "REAL_DEVICE", "channels", channelIds.stream().map(channels::get).toList())));
        // 题目及事实快照在建单时生成，异步等待期间的编辑不会改变执行内容。
        for (long questionId : questionIds) {
            var question = questions.get(questionId);
            var snapshot = new HashMap<String, Object>();
            snapshot.put("question", question.questionText());
            snapshot.put("category", question.category());
            snapshot.put("standardAnswer", question.standardAnswer());
            snapshot.put("facts", monitoring.activeFacts(enterprise, brand, questionId));
            String serialized = write(snapshot);
            for (long channel : channelIds) {
                tasks.enqueue(enterprise, brand, batch, questionId, channel, serialized);
            }
        }
        return batch;
    }

    @Transactional(readOnly = true)
    public List<DeviceBatchTaskRow> batch(Viewer actor, long brand, long batch) {
        brands.requireBrand(actor, brand);
        var rows = tasks.tasks(actor.enterpriseId(), brand, batch);
        if (rows.isEmpty()) {
            throw notFound();
        }
        return rows;
    }

    public List<DeviceBatchRow> batches(Viewer actor, long brand) {
        brands.requireBrand(actor, brand);
        return tasks.batches(actor.enterpriseId(), brand);
    }

    @Transactional(readOnly = true)
    public CaptureResult result(Viewer actor, long brand, long batch, long result) {
        String answer = scopedAnswer(actor, brand, batch, result);
        return new CaptureResult(answer, tasks.citations(result),
                tasks.hasScreenshot(actor.enterpriseId(), brand, result));
    }

    /** 当前品牌允许回查的完整采集证据。 */
    public record CaptureResult(String answer, List<DeviceCaptureCitationRow> citations, boolean screenshot) {}

    @Transactional(readOnly = true)
    public byte[] screenshot(Viewer actor, long brand, long batch, long result) {
        scopedAnswer(actor, brand, batch, result);
        return tasks.screenshot(actor.enterpriseId(), brand, result).orElseThrow(DeviceCollectionService::notFound);
    }

    private String scopedAnswer(Viewer actor, long brand, long batch, long result) {
        brands.requireBrand(actor, brand);
        return tasks.answer(actor.enterpriseId(), brand, batch, result).orElseThrow(DeviceCollectionService::notFound);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Optional<DeviceCollectionLeaseResponse> claim(long device, String credential,
                                                        String platformCode, String channelCode, String sessionRef) {
        long enterprise = deviceAgents.lockDevice(device, credential);
        tasks.expire(enterprise, MAX_ATTEMPTS);
        return tasks.candidate(enterprise, device, platformCode, channelCode, sessionRef).map(task -> {
            String token = UUID.randomUUID().toString();
            var expires = tasks.claim(enterprise, device, task, token, LEASE_SECONDS);
            return new DeviceCollectionLeaseResponse(task.taskId(), task.batchId(), device, token, expires,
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
            var citations = validatedCitations(input.citations());
            byte[] screenshot = decodeScreenshot(input.screenshotPng());
            long result = tasks.saveResult(enterprise, lease, answer, model);
            int sequence = 1;
            for (DeviceCaptureCitation citation : citations) {
                monitoring.insertCitation(result, sequence++, citation.url(), citation.snippet());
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

    private static List<DeviceCaptureCitation> validatedCitations(List<DeviceCaptureCitation> citations) {
        if (citations == null) {
            return List.of();
        }
        if (citations.size() > MAX_CITATIONS) {
            throw invalid("引用数量超过上限");
        }
        for (var citation : citations) {
            if (citation == null || citation.url() == null || citation.url().length() > 2048
                    || (citation.snippet() != null && citation.snippet().length() > 2000)) {
                throw invalid("引用地址或标题无效");
            }
            try {
                URI url = URI.create(citation.url());
                if (url.getHost() == null || url.getUserInfo() != null
                        || !("https".equalsIgnoreCase(url.getScheme()) || "http".equalsIgnoreCase(url.getScheme()))) {
                    throw invalid("引用地址必须为 HTTP 或 HTTPS 链接");
                }
            } catch (IllegalArgumentException ex) {
                throw invalid("引用地址格式无效");
            }
        }
        return citations;
    }

    /** 仅接收体积和画布尺寸受限的 PNG，避免把任意内容作为图片附加。 */
    private static byte[] decodeScreenshot(String value) {
        if (value == null) {
            return null;
        }
        if (value.length() > 4 * ((MAX_SCREENSHOT_BYTES + 2) / 3)) {
            throw invalid("截图超过 1 MiB");
        }
        byte[] png;
        try {
            png = Base64.getDecoder().decode(value);
        } catch (IllegalArgumentException ex) {
            throw invalid("截图编码无效");
        }
        if (png.length < 33 || png.length > MAX_SCREENSHOT_BYTES) {
            throw invalid("截图大小无效");
        }
        var header = ByteBuffer.wrap(png);
        if (header.getLong() != 0x89504e470d0a1a0aL || header.getInt() != 13 || header.getInt() != 0x49484452) {
            throw invalid("截图必须为 PNG");
        }
        int width = header.getInt();
        int height = header.getInt();
        if (width < 1 || width > 4096 || height < 1 || height > 4096) {
            throw invalid("截图尺寸无效");
        }
        return png;
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("采集任务快照序列化失败", ex);
        }
    }

    private static LinkedHashSet<Long> selected(List<Long> ids, int max, String message) {
        if (ids == null || ids.isEmpty() || ids.size() > max || ids.stream().anyMatch(id -> id == null || id <= 0)) {
            throw invalid(message);
        }
        return new LinkedHashSet<>(ids);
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
