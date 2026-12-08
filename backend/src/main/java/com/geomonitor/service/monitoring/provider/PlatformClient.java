package com.geomonitor.service.monitoring.provider;

import java.util.List;

/** 模型平台适配接口。调用端只传问题正文，供应商凭据由适配器读取。 */
public interface PlatformClient {
    String platformCode();

    Response collect(String question);

    record Citation(String url, String snippet) {}

    record Response(String answer, String model, List<Citation> citations, String failure) {
        static Response failed(String failure) {
            return new Response(null, null, List.of(), failure);
        }
    }
}
