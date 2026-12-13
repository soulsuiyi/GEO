package com.geomonitor.report.dto;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

import com.geomonitor.report.repository.projection.MonitoringFailureRow;

/**
 * 报告中未取得回答的采集任务。
 *
 * @param taskId 对应的采集任务 ID
 * @param platform 任务所属平台的展示名称
 * @param sourceLayer 任务所属来源层
 * @param failureCode 用于报告展示的标准失败编码
 * @param question 采集时的题目快照
 * @param retryCount 首次请求之后的尝试数，未保存尝试时为空
 * @param attempts 按请求序号排列的耗时和失败原因
 */
public record MonitoringFailureResponse(long taskId, String platform, String sourceLayer, String failureCode,
                                        String question, Integer retryCount, List<Attempt> attempts) {
    /** 按任务合并请求记录，保留仓储返回的任务与请求顺序。 */
    public static List<MonitoringFailureResponse> from(List<MonitoringFailureRow> rows) {
        var grouped = new LinkedHashMap<Long, List<MonitoringFailureRow>>();
        for (var row : rows) grouped.computeIfAbsent(row.taskId(), id -> new ArrayList<>()).add(row);
        return grouped.values().stream().map(MonitoringFailureResponse::fromTask).toList();
    }

    private static MonitoringFailureResponse fromTask(List<MonitoringFailureRow> rows) {
        var task = rows.get(0);
        var attempts = rows.stream().filter(row -> row.attemptNo() != null)
                .map(row -> new Attempt(row.attemptNo(),row.attemptFailureCode(),row.durationMs())).toList();
        Integer retries = attempts.isEmpty() ? null : attempts.get(attempts.size() - 1).attemptNo() - 1;
        return new MonitoringFailureResponse(task.taskId(),task.platform(),task.sourceLayer(),task.failureCode(),
                task.question(),retries,attempts);
    }

    /** 单次请求执行记录，耗时使用毫秒。 */
    public record Attempt(int attemptNo, String failureCode, Long durationMs) {}
}
