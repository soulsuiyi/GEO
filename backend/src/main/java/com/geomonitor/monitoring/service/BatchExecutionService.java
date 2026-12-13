package com.geomonitor.monitoring.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.geomonitor.collection.strategy.CollectionSample;
import com.geomonitor.collection.strategy.CollectionStrategy;
import com.geomonitor.collection.strategy.CollectionStrategy.ChannelSummary;
import com.geomonitor.collection.strategy.CollectionStrategy.Observation;
import com.geomonitor.common.constants.BusinessTime;
import com.geomonitor.common.enums.QuestionPriority;
import com.geomonitor.common.exception.BusinessErrors;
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
    private final TransactionTemplate transaction;

    public BatchExecutionService(MonitoringRepository repository,
                                 ObjectMapper json,
                                 PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.json = json;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    LongSupplier prepareRun(long enterprise, long brand, long actor, Long planId, String trigger,
                                    List<MonitoringQuestionRow> questions, List<MonitoringChannelRow> channels,
                                    CollectionStrategy strategy, Long webBatchId) {
        if (channels.isEmpty()) throw BusinessErrors.conflict("暂无启用的采集渠道");
        if (questions.size() > strategy.maxQuestions()) {
            throw BusinessErrors.conflict("单次最多处理 " + strategy.maxQuestions() + " 道已启用问题");
        }
        var start = now();
        // 保存发起时的平台和渠道，供历史汇总回查。
        var coverage = new HashMap<String, Object>(Map.of("mode", strategy.mode(), "channels", channels));
        if (webBatchId != null) coverage.put("webBatchId", webBatchId);
        var platformSnapshot = write(coverage);
        long batchId = repository.insertBatch(enterprise, brand, planId, trigger, start, platformSnapshot);
        var batch = new CollectionBatch(enterprise, brand, actor, planId, batchId, start, platformSnapshot);

        // 读取事实快照后先提交批次，外部调用期间不持有品牌或计划锁。
        var inputs = questions.stream().map(question -> new QuestionSnapshot(question,
                repository.activeFacts(enterprise, brand, question.id()))).toList();
        if (strategy.external()) return () -> collectBatch(batch, inputs, channels, strategy);
        long reportId = collectBatch(batch, inputs, channels, strategy);
        return () -> reportId;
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
                var started = now();
                var sample = strategy.collect(channel, question, input.facts(), () -> apiStopReason(batch, channel));
                var finished = now();

                // 每条外部采样独立回写。先复核企业和品牌仍启用，再保存本条任务与结果。
                if (strategy.external()) {
                    transaction.executeWithoutResult(status -> {
                        lockActiveBrand(batch);
                        saveSample(batch, channel, input, sample, started, finished, strategy.ruleVersion());
                    });
                } else {
                    saveSample(batch, channel, input, sample, started, finished, strategy.ruleVersion());
                }
                observations.add(new Observation(sample, input.facts().size(), question.category()));
            }
            if (!observations.isEmpty()) summary.add(strategy.summarize(channel, observations));
        }
        if (summary.isEmpty()) throw BusinessErrors.conflict("这一轮没有到期的采集样本");
        if (!strategy.external()) {
            return saveReport(batch, batch.start().plusSeconds(1), strategy, summary);
        }
        return transaction.execute(status -> {
            lockActiveBrand(batch);
            var end = now();
            repository.finishBatch(batch.enterprise(), batch.brand(), batch.id(), end);
            return saveReport(batch, end, strategy, summary);
        });
    }

    private void saveSample(CollectionBatch batch, MonitoringChannelRow channel, QuestionSnapshot input,
                            CollectionSample sample, LocalDateTime started, LocalDateTime finished, String ruleVersion) {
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

        // 调用失败仍有任务和尝试记录，报告可以保留被选中但没有回答的平台。
        long task = repository.insertApiTask(batch.enterprise(), batch.brand(), batch.id(), input.question().id(),
                channel.id(), started, finished, sample.failure(), input.question(), channel.adapterCode());
        int attemptNo = 1;
        for (var attempt : sample.attempts()) {
            repository.insertApiAttempt(task, attemptNo++, attempt.startedAt(), attempt.finishedAt(), attempt.failure());
        }
        if (sample.failure() != null) return;
        long result = repository.insertApiResult(batch.enterprise(), batch.brand(), task, input.question(), write(input.facts()),
                write(Map.of("simulated", false, "channelId", channel.id())), sample.answer(), sample.model(), finished);
        int sequence = 1;
        for (var citation : sample.citations()) {
            repository.insertCitation(result, sequence++, citation.url(), citation.snippet(), citation.origin());
        }
    }

    private String apiStopReason(CollectionBatch batch, MonitoringChannelRow channel) {
        if (!repository.isApiChannelCurrent(channel.id(), channel.adapterCode())) return "API_CHANNEL_DISABLED";
        if (batch.planId() != null && !repository.isPlanActive(batch.enterprise(), batch.brand(), batch.planId())) {
            return "API_PLAN_PAUSED";
        }
        return now().isAfter(batch.start().plusMinutes(2)) ? "API_BATCH_TIMEOUT" : null;
    }

    private void lockActiveBrand(CollectionBatch batch) {
        if (!repository.lockActiveBrand(batch.enterprise(), batch.brand())) throw BusinessErrors.notFound();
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
