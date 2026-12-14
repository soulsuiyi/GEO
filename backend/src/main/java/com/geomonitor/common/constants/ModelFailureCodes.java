package com.geomonitor.common.constants;

import java.util.Set;

/** 采集和自动核验共用的瞬时故障编码。凭据、参数和证据校验错误不自动重试。 */
public final class ModelFailureCodes {
    public static final Set<String> RETRYABLE = Set.of("API_TIMEOUT", "API_NETWORK_ERROR", "API_HTTP_408",
            "API_HTTP_429", "API_HTTP_500", "API_HTTP_502", "API_HTTP_503", "API_HTTP_504");

    private ModelFailureCodes() {}
}
