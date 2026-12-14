package com.geomonitor.collection.api;

import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** 核验模型使用独立开关与连接配置，不复用采集账号或渠道密钥。 */
@Component
@Profile("mysql")
public class ReviewModelClient {
    private final ChatCompletionsTransport transport;
    private final Environment env;

    public ReviewModelClient(ChatCompletionsTransport transport, Environment env) {
        this.transport = transport;
        this.env = env;
    }

    public boolean enabled() {
        return env.getProperty("GEO_REVIEW_ENABLED",Boolean.class,false)
                && !env.getProperty("GEO_REVIEW_API_ENDPOINT","").isBlank()
                && !env.getProperty("GEO_REVIEW_MODEL","").isBlank()
                && !env.getProperty("GEO_REVIEW_API_KEY","").isBlank();
    }

    public PlatformClient.Response analyze(String prompt) {
        if (!enabled()) return PlatformClient.Response.failed("REVIEW_DISABLED");
        return transport.collect("GEO_REVIEW","","",prompt,null,15000);
    }
}
