package com.geomonitor.monitoring.service;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.geomonitor.collection.strategy.CollectionStrategy;
import com.geomonitor.common.exception.BusinessErrors;
import com.geomonitor.monitoring.repository.MonitoringRepository;
import com.geomonitor.monitoring.repository.projection.MonitoringChannelRow;
import com.geomonitor.monitoring.repository.projection.MonitoringQuestionRow;

/** 诊断与监控计划共用同一套策略顺序、渠道范围和选题上限。 */
@Service
@Profile("mysql")
class MonitoringSelection {
    private final MonitoringRepository repository;
    private final List<CollectionStrategy> strategies;

    MonitoringSelection(MonitoringRepository repository, List<CollectionStrategy> strategies) {
        this.repository = repository;
        this.strategies = List.copyOf(strategies);
    }

    Optional<CollectionStrategy> defaultStrategy() {
        return strategies.stream().filter(CollectionStrategy::enabled).findFirst();
    }

    List<String> enabledModes() {
        return strategies.stream().filter(CollectionStrategy::enabled).map(CollectionStrategy::mode).toList();
    }

    Optional<CollectionStrategy> forMode(String mode) {
        return strategies.stream().filter(candidate -> candidate.mode().equals(mode) && candidate.enabled()).findFirst();
    }

    CollectionStrategy forReport(String version) {
        return strategies.stream().filter(candidate -> candidate.ruleVersion().equals(version))
                .findFirst().filter(CollectionStrategy::enabled).orElseThrow(MonitoringSelection::modeUnavailable);
    }

    /** Spring 按策略顺序注入列表，首个启用策略用于新建诊断和计划。 */
    CollectionStrategy currentStrategy() {
        return defaultStrategy()
                .orElseThrow(MonitoringSelection::modeUnavailable);
    }

    static ResponseStatusException modeUnavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "当前采集模式未启用");
    }

    List<MonitoringChannelRow> availableChannels(CollectionStrategy strategy) {
        return repository.channels().stream().filter(strategy::supports).toList();
    }

    /** 在当前模式的可用渠道内核对每个选中平台，避免遗漏无效平台后仍执行其余任务。 */
    List<MonitoringChannelRow> selectChannels(CollectionStrategy strategy, List<Long> platformIds) {
        if (platformIds == null || platformIds.isEmpty() || platformIds.stream().anyMatch(id -> id == null || id <= 0)) {
            throw BusinessErrors.badRequest("请选择至少一个可用平台");
        }
        var requested = new HashSet<>(platformIds);
        var channels = availableChannels(strategy).stream().filter(c -> requested.contains(c.platformId())).toList();
        if (channels.stream().map(MonitoringChannelRow::platformId).distinct().count() != requested.size()) {
            throw BusinessErrors.badRequest("所选平台包含不可用渠道");
        }
        return channels;
    }

    List<MonitoringQuestionRow> limitQuestions(CollectionStrategy strategy, List<MonitoringQuestionRow> questions, Integer limit) {
        int max = strategy.maxQuestions();
        int effective = limit == null ? strategy.defaultQuestionLimit(questions.size()) : limit;
        if (limit != null && (limit < 1 || limit > max)) {
            throw BusinessErrors.badRequest("题量须在 1 至 " + max + " 之间");
        }
        return questions.stream().limit(effective).toList();
    }
}
