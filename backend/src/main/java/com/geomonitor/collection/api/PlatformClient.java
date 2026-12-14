package com.geomonitor.collection.api;

import java.util.List;

import com.geomonitor.common.enums.CitationOrigin;

/** 模型平台适配接口。调用端只传问题正文，供应商凭据由适配器读取。 */
public interface PlatformClient {
    /** 对应数据库 platform.code。新增供应商时注册同编码的适配器及 API 渠道。 */
    String platformCode();

    /** 稳定实现编码，保存到渠道配置和新建任务。 */
    default String adapterCode() { return platformCode() + "_API"; }

    /** 渠道未覆盖密钥或超时时，分别沿用服务端配置。 */
    default Response collect(String question, String channelKey, Integer timeoutMs) {
        return collect(question, channelKey, timeoutMs, null);
    }

    /** 核验可独立指定模型，采集传 null 继续使用原有配置。 */
    Response collect(String question, String channelKey, Integer timeoutMs, String modelOverride);

    default Response collect(String question) {
        return collect(question, null, null);
    }

    /**
     * 供应商返回的引用。
     *
     * @param url 引用来源链接
     * @param snippet 对应原文片段，供应商未返回时为空
     * @param origin 引用的数据来源
     */
    record Citation(String url, String snippet, CitationOrigin origin) {
        public Citation(String url, String snippet) { this(url, snippet, CitationOrigin.API_STRUCTURED); }
    }

    /**
     * 供应商适配后的采集响应。
     *
     * @param answer 回答原文，失败时为空
     * @param model 平台返回的模型版本，缺失时使用请求模型
     * @param citations 供应商返回的有效链接格式引用，缺失时为空列表
     * @param failure 标准失败编码，成功时为空
     * @param retryAfterSeconds 供应商建议等待的秒数，未提供时为空
     */
    record Response(String answer, String model, List<Citation> citations, String failure, Long retryAfterSeconds) {
        public Response(String answer, String model, List<Citation> citations, String failure) {
            this(answer, model, citations, failure, null);
        }
        public static Response failed(String failure) {
            return new Response(null, null, List.of(), failure);
        }
    }
}
