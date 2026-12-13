package com.geomonitor.collection.device.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.geomonitor.account.repository.CollectionAccountRepository;
import com.geomonitor.account.repository.projection.CollectionChannelRow;
import com.geomonitor.account.service.CollectionAccountService;
import com.geomonitor.brand.service.BrandAccessService;
import com.geomonitor.collection.device.dto.DeviceCollectionBatchRequest;
import com.geomonitor.collection.device.repository.DeviceCollectionRepository;
import com.geomonitor.collection.device.repository.projection.DeviceBatchRow;
import com.geomonitor.collection.device.repository.projection.DeviceBatchTaskRow;
import com.geomonitor.collection.device.repository.projection.DeviceCaptureCitationRow;
import com.geomonitor.common.constants.BusinessTime;
import com.geomonitor.common.dto.PageRequest;
import com.geomonitor.common.repository.projection.PageRows;
import com.geomonitor.monitoring.repository.MonitoringRepository;
import com.geomonitor.monitoring.repository.projection.MonitoringQuestionRow;
import com.geomonitor.security.service.AuthService.Viewer;

/** 创建授权设备批次，并按企业与品牌查询采集结果和截图。 */
@Service
@Profile("mysql")
public class DeviceCollectionService {
    private static final int MAX_QUESTIONS = 100;
    private static final int MAX_CHANNELS = 24;
    private final DeviceCollectionRepository tasks;
    private final MonitoringRepository monitoring;
    private final CollectionAccountRepository accounts;
    private final CollectionAccountService accountService;
    private final BrandAccessService brands;
    private final ObjectMapper json;
    private final Clock clock;

    public DeviceCollectionService(DeviceCollectionRepository tasks, MonitoringRepository monitoring,
                                   CollectionAccountRepository accounts, CollectionAccountService accountService,
                                   BrandAccessService brands, ObjectMapper json, Clock clock) {
        this.tasks = tasks;
        this.monitoring = monitoring;
        this.accounts = accounts;
        this.accountService = accountService;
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
        var channels = accounts.channels().stream().filter(channel -> channel.adapterCode() != null).collect(Collectors.toMap(CollectionChannelRow::id, Function.identity()));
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

        long batch = monitoring.insertBatch(enterprise, brand, null, "MANUAL", LocalDateTime.now(clock.withZone(BusinessTime.OFFSET)),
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
                tasks.enqueue(enterprise, brand, batch, questionId, channel, serialized, channels.get(channel).adapterCode());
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
    public PageRows<DeviceBatchRow> batchPage(Viewer actor, long brandId, PageRequest page) {
        brands.requireBrand(actor, brandId);
        return tasks.batchPage(actor.enterpriseId(), brandId, page);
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
