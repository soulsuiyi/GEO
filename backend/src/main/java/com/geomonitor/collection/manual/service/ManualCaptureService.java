package com.geomonitor.collection.manual.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.geomonitor.account.repository.CollectionAccountRepository;
import com.geomonitor.brand.service.BrandAccessService;
import com.geomonitor.collection.device.dto.DeviceCaptureCitation;
import com.geomonitor.collection.device.repository.DeviceCollectionRepository;
import com.geomonitor.collection.manual.dto.ManualCaptureDecisionRequest;
import com.geomonitor.collection.manual.dto.ManualCaptureRequest;
import com.geomonitor.collection.manual.entity.ManualCaptureReview;
import com.geomonitor.collection.manual.repository.ManualCaptureRepository;
import com.geomonitor.collection.manual.repository.projection.ManualCaptureRow;
import com.geomonitor.common.constants.BusinessTime;
import com.geomonitor.common.dto.PageRequest;
import com.geomonitor.common.enums.CitationOrigin;
import com.geomonitor.common.enums.EnterpriseRole;
import com.geomonitor.common.enums.EnumCodes;
import com.geomonitor.common.enums.ManualCaptureStatus;
import com.geomonitor.common.exception.BusinessErrors;
import com.geomonitor.common.repository.projection.PageRows;
import com.geomonitor.evidence.service.CaptureEvidence;
import com.geomonitor.monitoring.repository.MonitoringRepository;
import com.geomonitor.security.service.AuthService;
import com.geomonitor.security.service.AuthService.Viewer;
import com.geomonitor.tenant.repository.TenantRepository;

@Service
@Profile("mysql")
public class ManualCaptureService {
    private final ManualCaptureRepository reviews;
    private final MonitoringRepository monitoring;
    private final CollectionAccountRepository accounts;
    private final DeviceCollectionRepository evidence;
    private final BrandAccessService brands;
    private final TenantRepository tenants;
    private final ObjectMapper json;
    private final Clock clock;

    public ManualCaptureService(ManualCaptureRepository reviews, MonitoringRepository monitoring,
                                CollectionAccountRepository accounts, DeviceCollectionRepository evidence,
                                BrandAccessService brands, TenantRepository tenants, ObjectMapper json, Clock clock) {
        this.reviews = reviews;
        this.monitoring = monitoring;
        this.accounts = accounts;
        this.evidence = evidence;
        this.brands = brands;
        this.tenants = tenants;
        this.json = json;
        this.clock = clock;
    }

    @Transactional
    public long submit(Viewer actor, long brand, ManualCaptureRequest input) {
        brands.requireEditor(actor);
        brands.lockWritableBrand(actor, brand);
        long enterprise = actor.enterpriseId();
        if (accounts.channels().stream().noneMatch(channel -> channel.id() == input.channelId())) {
            throw BusinessErrors.badRequest("请选择已启用的真实端采样渠道");
        }
        var questions = monitoring.selectedQuestions(enterprise, brand, List.of(input.questionId()));
        if (questions.isEmpty()) throw BusinessErrors.notFound();
        var question = questions.get(0);
        if (input.capturedAt() == null || input.capturedAt().isAfter(clock.instant())
                || input.capturedAt().isBefore(java.time.Instant.parse("1000-01-01T00:00:00Z"))) {
            throw BusinessErrors.badRequest("请填写有效且不晚于当前时刻的采样时间");
        }
        String answer = AuthService.required(input.answer(), 200_000, "请填写有效的回答原文");
        var citations = CaptureEvidence.validatedCitations(input.citations());
        byte[] screenshot = CaptureEvidence.decodeScreenshot(input.screenshotPng());
        if (citations.isEmpty() && screenshot == null) {
            throw BusinessErrors.badRequest("至少提交一个引用链接或截图作为证据");
        }
        // 保存采样当时的题目和事实，后续题库编辑不会改写审核证据。
        Map<String, Object> snapshot = new HashMap<>();
        snapshot.put("question", question.questionText());
        snapshot.put("standardAnswer", question.standardAnswer());
        snapshot.put("category", question.category());
        snapshot.put("facts", monitoring.activeFacts(enterprise, brand, question.id()));
        Long file = screenshot == null ? null : evidence.saveScreenshotFile(enterprise, brand, screenshot);
        long id = reviews.submit(enterprise, brand, input.channelId(), question.id(), write(snapshot), answer,
                write(citations), file, LocalDateTime.ofInstant(input.capturedAt(), BusinessTime.OFFSET), actor.userId());
        audit(actor, brand, id, "SUBMIT");
        return id;
    }

    public List<ManualCaptureRow> list(Viewer actor, long brand, ManualCaptureStatus status) {
        requireRead(actor, brand);
        return reviews.list(actor.enterpriseId(), brand, status == null ? null : status.name());
    }

    @Transactional(readOnly = true)
    public PageRows<ManualCaptureRow> page(Viewer actor, long brandId, ManualCaptureStatus status, PageRequest page) {
        requireRead(actor, brandId);
        return reviews.page(actor.enterpriseId(), brandId, status == null ? "" : status.name(), page);
    }

    public Detail detail(Viewer actor, long brand, long id) {
        requireRead(actor, brand);
        var item = find(actor.enterpriseId(), brand, id, false);
        return new Detail(item.answer(), readCitations(item.citations()), item.screenshotFileId() != null);
    }

    public byte[] screenshot(Viewer actor, long brand, long id) {
        requireRead(actor, brand);
        var item = find(actor.enterpriseId(), brand, id, false);
        if (item.screenshotFileId() == null) throw BusinessErrors.notFound();
        return evidence.screenshotFile(item.enterpriseId(), brand, item.screenshotFileId())
                .orElseThrow(BusinessErrors::notFound);
    }

    @Transactional
    public void review(Viewer actor, long brand, long id, ManualCaptureDecisionRequest input) {
        if (!EnumCodes.contains(actor.role(), EnterpriseRole.ENTERPRISE_ADMIN, EnterpriseRole.REVIEWER)) {
            throw AuthService.forbidden();
        }
        brands.lockWritableBrand(actor, brand);
        var item = find(actor.enterpriseId(), brand, id, true);
        if (!ManualCaptureStatus.PENDING_REVIEW.name().equals(item.status())) {
            throw BusinessErrors.conflict("仅待审核的采样单可以审核");
        }
        var decision = input.decision();
        if (decision != ManualCaptureStatus.APPROVED && decision != ManualCaptureStatus.REJECTED) {
            throw BusinessErrors.badRequest("审核结论无效");
        }
        String note = input.note() == null ? null : input.note().strip();
        if ((note != null && note.length() > 1000)
                || (decision == ManualCaptureStatus.REJECTED && (note == null || note.isBlank()))) {
            throw BusinessErrors.badRequest("驳回时须填写原因，审核意见最多 1000 字");
        }

        Long batch = null;
        Long result = null;
        if (decision == ManualCaptureStatus.APPROVED) {
            // 行锁内完成发布及审核状态更新，避免重复审批生成两份结果。
            batch = monitoring.insertBatch(item.enterpriseId(), brand, null, "MANUAL", item.capturedAt(),
                    write(Map.of("mode", "REAL_MANUAL", "manualCaptureId", id, "channelId", item.channelId())));
            result = reviews.publishResult(item, batch);
            int sequence = 1;
            for (var citation : readCitations(item.citations())) {
                monitoring.insertCitation(result, sequence++, citation.url(), citation.snippet(), CitationOrigin.MANUAL);
            }
            if (item.screenshotFileId() != null) {
                evidence.linkScreenshot(item.enterpriseId(), brand, result, item.screenshotFileId());
            }
        }
        reviews.decide(item, decision.name(), note, actor.userId(), batch, result);
        audit(actor, brand, id, decision.name());
    }

    private void requireRead(Viewer actor, long brand) {
        if (!EnumCodes.contains(actor.role(), EnterpriseRole.ENTERPRISE_ADMIN, EnterpriseRole.OPERATOR, EnterpriseRole.REVIEWER)) {
            throw AuthService.forbidden();
        }
        brands.requireBrand(actor, brand);
    }

    private ManualCaptureReview find(long enterprise, long brand, long id, boolean lock) {
        return reviews.find(enterprise, brand, id, lock).orElseThrow(BusinessErrors::notFound);
    }

    private void audit(Viewer actor, long brand, long id, String action) {
        tenants.audit(actor.enterpriseId(), brand, actor.userId(), action, "MANUAL_CAPTURE", id, UUID.randomUUID().toString());
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("无法保存人工采样快照", failure);
        }
    }

    private List<DeviceCaptureCitation> readCitations(String value) {
        try {
            return json.readValue(value, new TypeReference<List<DeviceCaptureCitation>>() {});
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("无法读取人工采样引用", failure);
        }
    }

    /** 审核时可读取的回答内容和关联证据信息。 */
    public record Detail(String answer, List<DeviceCaptureCitation> citations, boolean screenshot) {}
}
