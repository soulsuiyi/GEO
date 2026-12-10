package com.geomonitor.service.monitoring.collection;

import java.util.List;
import java.time.LocalDateTime;

import com.geomonitor.common.enums.CitationOrigin;
/**
 * 一次采样的标准结果。
 *
 * @param answer 回答原文，失败时为空
 * @param model 返回的模型版本或模拟口径标识，失败时为空
 * @param citations 真实采集所得的候选引用，缺失时为空列表
 * @param failure 标准失败编码，成功时为空
 * @param simulation 模拟判定数据，真实采集时为空
 * @param attempts 各次供应商请求的时间与结果，不包含请求正文或凭据
 */
public record CollectionSample(String answer, String model, List<Citation> citations, String failure,
                               SimulationAssessment simulation, List<Attempt> attempts) {
    public CollectionSample(String answer, String model, List<Citation> citations, String failure,
                            SimulationAssessment simulation) {
        this(answer, model, citations, failure, simulation, List.of());
    }

    /** 一次实际发送的 API 请求。 */
    public record Attempt(LocalDateTime startedAt, LocalDateTime finishedAt, String failure) {}
    /**
     * 接口返回或从模型正文提取的引用。
     *
     * @param url 来源链接
     * @param snippet 平台返回的片段，未返回时为空
     * @param origin 引用的数据来源
     */
    public record Citation(String url, String snippet, CitationOrigin origin) {}

    /**
     * 本地模拟核验标记。
     *
     * @param mentioned 样本是否提及目标品牌
     * @param recommended 样本是否推荐目标品牌
     * @param accurate 模拟事实核验是否正确
     * @param cited 样本是否生成模拟引用
     * @param valid 模拟引用是否有效
     */
    public record SimulationAssessment(boolean mentioned, boolean recommended, boolean accurate, boolean cited,
                                       boolean valid) {}
}
