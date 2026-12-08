package com.geomonitor.service.monitoring.collection;

import java.util.List;

/** 一次采样的标准结果。模拟核验数据只在模拟模式下产生。 */
public record CollectionSample(String answer, String model, List<Citation> citations, String failure,
                               SimulationAssessment simulation) {
    public record Citation(String url, String snippet) {}

    public record SimulationAssessment(boolean mentioned, boolean recommended, boolean accurate, boolean cited,
                                       boolean valid) {}
}
