package com.geomonitor.monitoring.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.geomonitor.collection.strategy.CollectionSample;
import com.geomonitor.collection.strategy.CollectionStrategy;
import com.geomonitor.collection.strategy.CollectionStrategy.ChannelSummary;
import com.geomonitor.collection.strategy.CollectionStrategy.Observation;
import com.geomonitor.common.constants.BusinessTime;
import com.geomonitor.common.enums.QuestionPriority;
import com.geomonitor.common.exception.BusinessErrors;
import com.geomonitor.monitoring.dto.RunResponse;
import com.geomonitor.monitoring.repository.MonitoringRepository;
import com.geomonitor.monitoring.repository.projection.MonitoringChannelRow;
import com.geomonitor.monitoring.repository.projection.MonitoringFactRow;
import com.geomonitor.monitoring.repository.projection.MonitoringQuestionRow;

/** 在调用方事务内准备批次，真实外部请求延迟到提交后执行。 */
@Service
@Profile("mysql")
public class BatchExecutionService {
    private final MonitoringRepository repository;
    private final ObjectMapper json;
    private final ApiBatchService api;

    public BatchExecutionService(MonitoringRepository repository,
                                 ObjectMapper json,
                                 ApiBatchService api) {
        this.repository = repository;
        this.json = json;
        this.api = api;
    }

    RunResponse prepareRun(long enterprise, long brand, long actor, Long planId, String trigger,
                                    List<MonitoringQuestionRow> questions, List<MonitoringChannelRow> channels,
                                    CollectionStrategy strategy, Long webBatchId) {
        if (channels.isEmpty()) throw BusinessErrors.conflict("暂无启用的采集渠道");
        if (questions.size() > strategy.maxQuestions()) {
            throw BusinessErrors.conflict("单次最多处理 " + strategy.maxQuestions() + " 道已启用问题");
        }
        var start = now();
        // 明确覆盖范围序列化顺序，使相同输入在不同进程里生成相同的诊断指纹。
        var coverage = new LinkedHashMap<String, Object>();
        coverage.put("mode", strategy.mode());
        coverage.put("channels", channels);
        if (webBatchId != null) coverage.put("webBatchId", webBatchId);
        var platformSnapshot = write(coverage);
        if (strategy.external()) {
            return api.enqueue(enterprise, brand, actor, planId, trigger, questions, channels, start, platformSnapshot);
        }
        long batchId = repository.insertBatch(enterprise, brand, planId, trigger, start, platformSnapshot);
        var batch = new CollectionBatch(enterprise, brand, actor, planId, batchId, start, platformSnapshot);

        // 模拟数据在当前事务内生成，仍兼容原同步入口。
        var inputs = questions.stream().map(question -> new QuestionSnapshot(question,
                repository.activeFacts(enterprise, brand, question.id()))).toList();
        return new RunResponse(null, collectBatch(batch, inputs, channels, strategy));
    }

    private long collectBatch(CollectionBatch batch, List<QuestionSnapshot> questions,
                              List<MonitoringChannelRow> channels, CollectionStrategy strategy) {
        List<ChannelSummary> summary = new ArrayList<>();
        for (var channel : channels) {
            List<Observation> observations = new ArrayList<>();
            for (var input : questions) {
                var question = input.question();
                // 持续监控中，真实端渠道的普通题采用 7 天采样间隔。
                if (batch.planId() != null && "REAL".equals(channel.layer())
                        && QuestionPriority.GENERAL.name().equals(question.priority())
                        && repository.sampledRecently(batch.enterprise(), batch.brand(), batch.planId(),
                                question.id(), channel.id())) continue;
                var sample = strategy.collect(channel, question, input.facts());
                saveSample(batch, channel, input, sample, strategy.ruleVersion());
                observations.add(new Observation(sample, input.facts().size(), question.category()));
            }
            if (!observations.isEmpty()) summary.add(strategy.summarize(channel, observations));
        }
        if (summary.isEmpty()) throw BusinessErrors.conflict("这一轮没有到期的采集样本");
        return saveReport(batch, batch.start().plusSeconds(1), strategy, summary);
    }

    private void saveSample(CollectionBatch batch, MonitoringChannelRow channel, QuestionSnapshot input,
                            CollectionSample sample, String ruleVersion) {
        var simulation = sample.simulation();
        if (simulation != null) {
            long result = repository.insertSimulatedResult(batch.enterprise(), batch.brand(), batch.id(), batch.start(),
                    channel, input.question(), write(input.facts()),
                    write(Map.of("simulated", true, "channelId", channel.id())), sample.answer(), sample.model());
            long assessment = repository.insertAssessment(result, ruleVersion, simulation.mentioned(), simulation.recommended());
            for (var fact : input.facts()) {
                repository.insertSimulatedFactCheck(assessment, fact.id(), simulation.accurate());
            }
            if (simulation.cited()) repository.insertSimulatedCitation(result, simulation.valid());
            return;
        }

        throw new IllegalStateException("模拟策略缺少评估结果");
    }

    private long saveReport(CollectionBatch batch, LocalDateTime end, CollectionStrategy strategy, List<ChannelSummary> summary) {
        return repository.insertReport(batch.enterprise(), batch.brand(), batch.actor(), batch.id(), batch.start(), end,
                strategy.ruleVersion(), batch.platformSnapshot(), write(summary));
    }

    /** 本批题目、标准答案及生效事实，作为回答追溯和本地核验的依据。 */
    private record QuestionSnapshot(MonitoringQuestionRow question, List<MonitoringFactRow> facts) {}

    /** 单轮采集的租户范围、计划关联及发起时快照。 */
    private record CollectionBatch(long enterprise, long brand, long actor, Long planId, long id,
                                   LocalDateTime start, String platformSnapshot) {}

    private static LocalDateTime now() {
        return LocalDateTime.now(BusinessTime.OFFSET);
    }

    private String write(Object value) {
        try { return json.writeValueAsString(value); }
        catch (JsonProcessingException e) { throw new IllegalStateException("Unable to write monitoring snapshot", e); }
    }
}
